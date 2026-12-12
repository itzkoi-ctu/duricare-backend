package ctu.project.duricare.knowledge.publication.repository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.knowledge.publication.config.PublicationConfig;
import ctu.project.duricare.knowledge.publication.dto.PublicationDtos;
import ctu.project.duricare.knowledge.publication.service.PublicationActivationGate;
import ctu.project.duricare.knowledge.publication.service.PublicationJson;
import ctu.project.duricare.knowledge.publication.service.PublicationWorkerVerification;

import static ctu.project.duricare.knowledge.publication.dto.PublicationWork.Lease;
import static ctu.project.duricare.knowledge.publication.dto.PublicationWork.OrphanNamespace;
import static ctu.project.duricare.knowledge.publication.dto.PublicationWork.mismatch;
import static ctu.project.duricare.knowledge.publication.service.PublicationCanonical.encode;
import static ctu.project.duricare.knowledge.publication.service.PublicationCanonical.hash;
import static ctu.project.duricare.knowledge.publication.service.PublicationCanonical.object;

/**
 * Short PG transactions only; every mutation re-locks source/revision/head/publications/job/run.
 */
@Repository
public class PublicationWorkerStore {
    private final PublicationRepository repo;
    private final PublicationSchema schema;
    private final PublicationActivationGate gate;
    private final PublicationConfig config;
    private final TransactionTemplate transaction;

    public PublicationWorkerStore(PublicationRepository repo, PublicationSchema schema, PublicationActivationGate gate,
            PublicationConfig config, PlatformTransactionManager manager) {
        this.repo = repo;
        this.schema = schema;
        this.gate = gate;
        this.config = config;
        transaction = new TransactionTemplate(manager);
        transaction.setTimeout(10);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    private String t(String table) {
        return repo.table(table);
    }

    private <T> T tx(Supplier<T> work) {
        return transaction.execute(status -> {
            schema.requireWorkerReady();
            return work.get();
        });
    }

    private UUID id(Object value) {
        return value == null ? null : UUID.fromString(value.toString());
    }

    private Map<String, Object> row(String sql, Object... args) {
        var rows = repo.jdbc().queryForList(sql, args);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public List<UUID> candidates() {
        schema.requireWorkerReady();
        return repo.jdbc().query("SELECT id FROM " + t("knowledge_publication_job")
                + " WHERE status IN ('QUEUED','RETRY_WAIT') AND (next_attempt_at IS NULL OR next_attempt_at<=clock_timestamp()) ORDER BY created_at,id LIMIT 100",
                (r, n) -> r.getObject(1, UUID.class));
    }

    private Map<String, Object> lock(UUID job) {
        return lock(job, true);
    }

    private Map<String, Object> lock(UUID job, boolean skipLocked) {
        // Hints/claim/heartbeat stay nonblocking. A foreground owner waits within
        // its unchanged transaction deadline, then rechecks lease and fencing;
        // transient contention must not look like loss and stop its heartbeat.
        String skip = skipLocked ? " SKIP LOCKED" : "";
        var hint = row("SELECT p.source_id,p.revision_id,p.id FROM " + t("knowledge_publication_job") + " j JOIN "
                + t("knowledge_publication") + " p ON p.id=j.publication_id WHERE j.id=?", job);
        if (hint == null) {
            return null;
        }
        UUID source = id(hint.get("source_id"));
        if (row("SELECT id FROM " + t("knowledge_source") + " WHERE id=? FOR UPDATE" + skip, source) == null) {
            return null;
        }
        repo.jdbc().queryForList("SELECT id FROM " + t("knowledge_source_revision") + " WHERE id=? FOR SHARE",
                hint.get("revision_id"));
        var head = repo.head(source, true);
        repo.jdbc().queryForList(
                "SELECT id FROM " + t("knowledge_publication") + " WHERE id IN (?,?) ORDER BY id FOR UPDATE",
                hint.get("id"), head.activePublicationId());
        var j = row("SELECT * FROM " + t("knowledge_publication_job") + " WHERE id=? FOR UPDATE" + skip, job);
        if (j != null && j.get("current_run_id") != null) {
            repo.jdbc().queryForList("SELECT id FROM " + t("knowledge_publication_run") + " WHERE id=? FOR UPDATE",
                    j.get("current_run_id"));
        }
        return j;
    }

    private boolean valid(Lease l, Map<String, Object> j) {
        return j != null && "RUNNING".equals(j.get("status")) && l.owner().equals(id(j.get("lease_owner")))
                && l.runId().equals(id(j.get("current_run_id"))) && l.fence() == ((Number) j.get("fence")).longValue()
                && Boolean.TRUE.equals(repo.jdbc().queryForObject(
                        "SELECT lease_until>clock_timestamp() FROM " + t("knowledge_publication_job") + " WHERE id=?",
                        Boolean.class, l.jobId()));
    }

    @SuppressWarnings("unchecked")
    private List<UUID> resolveCleanup(Map<String, Object> p, Map<String, Object> j) {
        var target = PublicationRepository.map(j.get("cleanup_target").toString());
        if (!target.keySet().equals(Set.of("publicationId", "indexRunIds"))
                || !p.get("id").toString().equals(target.get("publicationId"))) {
            throw mismatch();
        }
        var all = repo.jdbc().query("SELECT r.id FROM " + t("knowledge_publication_run") + " r JOIN "
                + t("knowledge_publication_job")
                + " x ON x.id=r.job_id WHERE r.publication_id=? AND x.kind='INDEX' AND NOT(?='ACTIVE' AND r.id=?::uuid) AND NOT EXISTS(SELECT FROM "
                + t("knowledge_publication_job")
                + " live WHERE live.current_run_id=r.id AND live.status='RUNNING') ORDER BY r.id",
                (r, n) -> r.getObject(1, UUID.class), p.get("id"), p.get("status"), p.get("accepted_run_id"));
        if (target.get("indexRunIds") == null) {
            if (!Set.of("REVOKED", "SUPERSEDED").contains(p.get("status"))) {
                throw mismatch();
            }
            return all;
        }
        var selected = ((List<Object>) target.get("indexRunIds")).stream().map(this::id)
                .sorted(Comparator.comparing(UUID::toString)).toList();
        if (selected.isEmpty() || selected.size() != new HashSet<>(selected).size() || !all.containsAll(selected)) {
            throw mismatch();
        }
        return selected;
    }

    public Lease claim(UUID job, UUID owner) {
        return tx(() -> {
            var j = lock(job);
            if (j == null || !Set.of("QUEUED", "RETRY_WAIT").contains(j.get("status"))) {
                return null;
            }
            if (!Boolean.TRUE.equals(repo.jdbc().queryForObject(
                    "SELECT claim_count<5 AND (next_attempt_at IS NULL OR next_attempt_at<=clock_timestamp()) FROM "
                            + t("knowledge_publication_job") + " WHERE id=?",
                    Boolean.class, job))) {
                return null;
            }
            var p = row("SELECT * FROM " + t("knowledge_publication") + " WHERE id=?", j.get("publication_id"));
            if ("INDEX".equals(j.get("kind")) && !"PENDING".equals(p.get("status"))) {
                return null;
            }
            UUID run = UUID.randomUUID();
            var claimed = row("UPDATE " + t("knowledge_publication_job")
                    + " SET status='RUNNING',phase=CASE WHEN kind='INDEX' THEN 'VALIDATE' ELSE 'CLEANUP' END,claim_count=claim_count+1,fence=fence+1,lease_owner=?,lease_until=clock_timestamp()+interval '120 seconds',current_run_id=?,updated_at=clock_timestamp(),next_attempt_at=null,error_code=null WHERE id=? RETURNING *",
                    owner, run, job);
            List<UUID> targets = "CLEANUP".equals(j.get("kind")) ? resolveCleanup(p, j) : List.of();
            var lease = new Lease(id(p.get("source_id")), id(p.get("id")), job, run, owner,
                    ((Number) claimed.get("fence")).longValue(), ((Number) claimed.get("claim_count")).intValue(),
                    ((Number) p.get("generation")).longValue(), j.get("kind").toString(),
                    PublicationJson.readValue(p.get("fingerprint").toString(), PublicationDtos.Fingerprint.class),
                    PublicationRepository.map(p.get("manifest").toString()), p.get("manifest_hash").toString(),
                    p.get("fingerprint_hash").toString(), targets);
            repo.jdbc().update("INSERT INTO " + t("knowledge_publication_run")
                    + "(id,job_id,publication_id,fence,status,started_at,last_lease_until,expected_points,verified_points,verification_receipt) VALUES (?,?,?,?,'RUNNING',clock_timestamp(),?,?,0,?::jsonb)",
                    run, job, p.get("id"), lease.fence(), claimed.get("lease_until"),
                    lease.kind().equals("INDEX") ? ((Number) p.get("chunk_count")).intValue() : 0,
                    lease.kind().equals("CLEANUP")
                            ? encode(PublicationWorkerVerification.cleanupReceipt(lease, false))
                            : null);
            event(lease, "CLAIMED", null, null);
            return lease;
        });
    }

    public boolean snapshotValid(Lease l) {
        return tx(() -> valid(l, lock(l.jobId(), false))
                && Boolean.TRUE.equals(repo.jdbc().queryForObject("SELECT " + repo.table("kp_snapshot_valid") + "(?)",
                        Boolean.class, l.publicationId())));
    }

    public boolean progress(Lease l, String phase) {
        if (!Set.of("VALIDATE", "EMBED", "INDEX", "VERIFY", "ACTIVATE", "CLEANUP").contains(phase)) {
            throw new IllegalArgumentException("Invalid phase");
        }
        return tx(() -> {
            if (!valid(l, lock(l.jobId(), false))) {
                return false;
            }
            repo.jdbc().update(
                    "UPDATE " + t("knowledge_publication_job") + " SET phase=?,updated_at=clock_timestamp() WHERE id=?",
                    phase, l.jobId());
            return true;
        });
    }

    public enum Renewal {
        RENEWED, BUSY, LOST
    }

    public Renewal renew(Lease l) {
        return tx(() -> {
            var locked = lock(l.jobId());
            if (locked == null) {
                // SKIP LOCKED is not proof of lease loss. This read never extends a lease;
                // all later writes still reacquire locks and validate the fencing token.
                boolean live = Boolean.TRUE.equals(repo.jdbc().queryForObject("SELECT EXISTS(SELECT FROM "
                        + t("knowledge_publication_job")
                        + " WHERE id=? AND status='RUNNING' AND lease_owner=? AND current_run_id=? AND fence=? AND lease_until>clock_timestamp())",
                        Boolean.class, l.jobId(), l.owner(), l.runId(), l.fence()));
                return live ? Renewal.BUSY : Renewal.LOST;
            }
            if (!valid(l, locked)) {
                return Renewal.LOST;
            }
            var j = row("UPDATE " + t("knowledge_publication_job")
                    + " SET lease_until=clock_timestamp()+interval '120 seconds',updated_at=clock_timestamp() WHERE id=? RETURNING lease_until",
                    l.jobId());
            repo.jdbc().update("UPDATE " + t("knowledge_publication_run") + " SET last_lease_until=? WHERE id=?",
                    j.get("lease_until"), l.runId());
            return Renewal.RENEWED;
        });
    }

    void event(Lease l, String action, String previous, String next) {
        repo.jdbc().update("INSERT INTO " + t("knowledge_publication_event")
                + "(id,source_id,publication_id,job_id,run_id,actor_kind,occurred_at,action,previous_status,new_status) VALUES (?,?,?,?,?,'WORKER',clock_timestamp(),?,?,?)",
                UUID.randomUUID(), l.sourceId(), l.publicationId(), l.jobId(), l.runId(), action, previous, next);
    }

    private void release(UUID job, String status, String error, Integer delay, boolean fence) {
        repo.jdbc().update("UPDATE " + t("knowledge_publication_job")
                + " SET status=?,error_code=?,next_attempt_at=CASE WHEN ?::int IS NULL THEN null ELSE clock_timestamp()+?*interval '1 second' END,lease_owner=null,lease_until=null,current_run_id=null,updated_at=clock_timestamp(),fence=fence+? WHERE id=?",
                status, error, delay, delay, fence ? 1 : 0, job);
    }

    public boolean complete(Lease l, Map<String, Object> receipt) {
        return tx(() -> {
            if (!valid(l, lock(l.jobId(), false))) {
                return false;
            }
            if (l.kind().equals("INDEX")) {
                repo.jdbc().update("UPDATE " + t("knowledge_publication_job")
                        + " SET phase='ACTIVATE',updated_at=clock_timestamp() WHERE id=?", l.jobId());
            }
            repo.jdbc().update("UPDATE " + t("knowledge_publication_run")
                    + " SET status=?,finished_at=clock_timestamp(),verified_points=expected_points,verification_receipt=?::jsonb,receipt_hash=? WHERE id=?",
                    l.kind().equals("INDEX") ? "VERIFIED" : "SUCCEEDED", encode(receipt),
                    hash("DURI-PUB-RECEIPT-1\n" + encode(receipt)), l.runId());
            if (l.kind().equals("CLEANUP")) {
                release(l.jobId(), "SUCCEEDED", null, null, false);
                event(l, "CLEANUP_SUCCEEDED", null, null);
                return true;
            }
            event(l, "VERIFIED", null, null);
            if (!config.activationRequested() || !gate.permitsActivation()) {
                release(l.jobId(), "WAITING_GATE", "GATE_UNAVAILABLE", null, false);
                event(l, "WAITING_GATE", null, null);
                return true;
            }
            activate(l);
            return true;
        });
    }

    private void activate(Lease l) {
        var h = repo.head(l.sourceId(), true);
        if (!l.publicationId().equals(h.pendingPublicationId())
                || !Boolean.TRUE.equals(repo.jdbc().queryForObject("SELECT " + repo.table("kp_snapshot_valid") + "(?)",
                        Boolean.class, l.publicationId()))) {
            throw mismatch();
        }
        if (h.activePublicationId() != null) {
            UUID old = h.activePublicationId();
            repo.jdbc()
                    .update("UPDATE " + t("knowledge_publication")
                            + " SET status='SUPERSEDED',superseded_at=clock_timestamp() WHERE id=? AND status='ACTIVE'",
                            old);
            repo.jdbc().update("INSERT INTO " + t("knowledge_publication_event")
                    + "(id,source_id,publication_id,actor_kind,occurred_at,action,previous_status,new_status) VALUES (?,?,?,'WORKER',clock_timestamp(),'SUPERSEDED','ACTIVE','SUPERSEDED')",
                    UUID.randomUUID(), l.sourceId(), old);
            enqueueCleanup(old, null);
        }
        repo.jdbc().update("UPDATE " + t("knowledge_publication_run") + " SET status='SUCCEEDED' WHERE id=?",
                l.runId());
        release(l.jobId(), "SUCCEEDED", null, null, false);
        repo.jdbc().update("UPDATE " + t("knowledge_publication")
                + " SET status='ACTIVE',accepted_run_id=?,activated_at=clock_timestamp() WHERE id=? AND status='PENDING'",
                l.runId(), l.publicationId());
        repo.jdbc().update("UPDATE " + t("knowledge_publication_head")
                + " SET version=version+1,active_publication_id=?,pending_publication_id=null,updated_at=clock_timestamp() WHERE source_id=?",
                l.publicationId(), l.sourceId());
        event(l, "ACTIVATED", "PENDING", "ACTIVE");
    }

    public boolean fail(Lease l, String code, boolean permanent) {
        if (!Set.of("EMBEDDING_TIMEOUT", "VECTOR_UNAVAILABLE", "RATE_LIMITED", "MANIFEST_MISMATCH",
                "FINGERPRINT_MISMATCH", "INELIGIBLE_SNAPSHOT", "CLEANUP_FAILED", "RETRY_EXHAUSTED").contains(code)) {
            throw new IllegalArgumentException("Uncontrolled failure code");
        }
        return tx(() -> {
            if (!valid(l, lock(l.jobId(), false))) {
                return false;
            }
            repo.jdbc()
                    .update("UPDATE " + t("knowledge_publication_run")
                            + " SET status='FAILED',finished_at=clock_timestamp(),error_code=? WHERE id=?", code,
                            l.runId());
            boolean terminal = permanent || l.claimCount() >= 5;
            release(l.jobId(), terminal ? "FAILED" : "RETRY_WAIT", code, terminal ? null : backoff(l.claimCount()),
                    false);
            event(l, "JOB_FAILED", null, null);
            return true;
        });
    }

    static int backoff(int claim) {
        if (claim < 1 || claim > 5) {
            throw new IllegalArgumentException("Invalid claim");
        }
        return 30 << (claim - 1);
    }

    public int expireLeases() {
        schema.requireWorkerReady();
        var ids = repo.jdbc().query("SELECT id FROM " + t("knowledge_publication_job")
                + " WHERE status='RUNNING' AND lease_until<=clock_timestamp() ORDER BY lease_until,id LIMIT 100",
                (r, n) -> r.getObject(1, UUID.class));
        int count = 0;
        for (UUID id : ids) {
            if (tx(() -> {
                var j = lock(id);
                if (j == null || !"RUNNING".equals(j.get("status")) || !Boolean.TRUE.equals(repo.jdbc().queryForObject(
                        "SELECT lease_until<=clock_timestamp() FROM " + t("knowledge_publication_job") + " WHERE id=?",
                        Boolean.class, id))) {
                    return false;
                }
                UUID run = this.id(j.get("current_run_id"));
                repo.jdbc().update("UPDATE " + t("knowledge_publication_run")
                        + " SET status='EXPIRED',finished_at=clock_timestamp(),error_code='LEASE_EXPIRED' WHERE id=?",
                        run);
                int claims = ((Number) j.get("claim_count")).intValue();
                release(id, claims >= 5 ? "FAILED" : "RETRY_WAIT", "LEASE_EXPIRED",
                        claims >= 5 ? null : backoff(claims), true);
                workerEventForRun(run, "LEASE_EXPIRED");
                return true;
            })) {
                count++;
            }
        }
        return count;
    }

    private void workerEventForRun(UUID run, String action) {
        repo.jdbc().update("INSERT INTO " + t("knowledge_publication_event")
                + "(id,source_id,publication_id,job_id,run_id,actor_kind,occurred_at,action) SELECT ?,p.source_id,p.id,r.job_id,r.id,'WORKER',clock_timestamp(),? FROM "
                + t("knowledge_publication_run") + " r JOIN " + t("knowledge_publication")
                + " p ON p.id=r.publication_id WHERE r.id=?", UUID.randomUUID(), action, run);
    }

    public int resumeWaiting() {
        if (!config.activationRequested() || !gate.permitsActivation()) {
            return 0;
        }
        schema.requireWorkerReady();
        var ids = repo.jdbc()
                .query("SELECT id FROM " + t("knowledge_publication_job")
                        + " WHERE status='WAITING_GATE' ORDER BY created_at,id LIMIT 100",
                        (r, n) -> r.getObject(1, UUID.class));
        int count = 0;
        for (UUID id : ids) {
            if (tx(() -> {
                var j = lock(id);
                if (j == null || !"WAITING_GATE".equals(j.get("status"))) {
                    return false;
                }
                UUID run = repo.jdbc().queryForObject(
                        "SELECT id FROM " + t("knowledge_publication_run") + " WHERE job_id=? AND fence=?", UUID.class,
                        id, j.get("fence"));
                boolean exhausted = ((Number) j.get("claim_count")).intValue() >= 5;
                repo.jdbc()
                        .update("UPDATE " + t("knowledge_publication_job")
                                + " SET status=?,error_code=?,updated_at=clock_timestamp() WHERE id=?",
                                exhausted ? "FAILED" : "QUEUED", exhausted ? "RETRY_EXHAUSTED" : null, id);
                repo.jdbc().update("UPDATE " + t("knowledge_publication_run")
                        + " SET status='CANCELLED',error_code='CANCELLED' WHERE id=?", run);
                workerEventForRun(run, exhausted ? "JOB_FAILED" : "CANCELLED");
                return true;
            })) {
                count++;
            }
        }
        return count;
    }

    private void enqueueCleanup(UUID publication, List<UUID> targets) {
        UUID job = UUID.randomUUID();
        String cleanup = encode(object("publicationId", publication, "indexRunIds", targets));
        repo.jdbc().update("INSERT INTO " + t("knowledge_publication_job")
                + "(id,publication_id,kind,status,created_at,updated_at,cleanup_target) VALUES (?,?,'CLEANUP','QUEUED',clock_timestamp(),clock_timestamp(),?::jsonb)",
                job, publication, cleanup);
        repo.jdbc().update("INSERT INTO " + t("knowledge_publication_event")
                + "(id,source_id,publication_id,job_id,actor_kind,occurred_at,action) SELECT ?,source_id,id,?,'WORKER',clock_timestamp(),'CLEANUP_QUEUED' FROM "
                + t("knowledge_publication") + " WHERE id=?", UUID.randomUUID(), job, publication);
    }

    /** Bounded read-only hints. Recent probes are soft scheduling state, never eligibility evidence. */
    public List<OrphanNamespace> orphanCandidates(Set<UUID> recentlyProbed, UUID afterPublication, int limit) {
        return orphanCandidates(recentlyProbed, afterPublication, limit, Map.of());
    }

    public List<OrphanNamespace> orphanCandidates(Set<UUID> recentlyProbed, UUID afterPublication, int limit,
            Map<UUID, UUID> runCursors) {
        if (runCursors == null || runCursors.size() > 4096 || recentlyProbed == null || recentlyProbed.size() > 4096 || limit < 1 || limit > 100) {
            throw new IllegalArgumentException("Invalid orphan scan bounds");
        }
        schema.requireWorkerReady();
        var args = new ArrayList<Object>();
        String prefix = "", probeJoin = "", runOrder = "coalesce(history.last_cleanup_at,r.last_lease_until),r.id";
        if (!runCursors.isEmpty()) {
            prefix = "WITH probe_cursor(publication_id,run_id) AS (VALUES "
                    + String.join(",", Collections.nCopies(runCursors.size(), "(?::uuid,?::uuid)")) + ") ";
            for (var publication : runCursors.keySet().stream().sorted(Comparator.comparing(UUID::toString)).toList()) {
                args.add(publication);
                args.add(runCursors.get(publication));
            }
            probeJoin = " LEFT JOIN probe_cursor pc ON pc.publication_id=r.publication_id ";
            runOrder = "CASE WHEN pc.run_id IS NULL OR r.id>pc.run_id THEN 0 ELSE 1 END,"
                    + "CASE WHEN pc.run_id IS NULL THEN coalesce(history.last_cleanup_at,r.last_lease_until) END,r.id";
        }
        String cursor = "";
        if (afterPublication != null) {
            cursor = " AND r.publication_id>?";
            args.add(afterPublication);
        }
        String excluded = "";
        if (!recentlyProbed.isEmpty()) {
            excluded = " AND r.id NOT IN (" + String.join(",", Collections.nCopies(recentlyProbed.size(), "?")) + ")";
            args.addAll(recentlyProbed.stream().sorted(Comparator.comparing(UUID::toString)).toList());
        }
        args.add(limit);
        // Rotate publications by UUID, and namespaces within each publication by retained cleanup history.
        // Excluding recently probed EMPTY runs lets other namespaces advance without inventing a cleanup job.
        return repo.jdbc().query(prefix + "SELECT id,job_id,publication_id FROM ("
                + "SELECT DISTINCT ON (r.publication_id) r.id,r.job_id,r.publication_id,coalesce(history.last_cleanup_at,r.last_lease_until) scan_at FROM "
                + t("knowledge_publication_run") + " r JOIN " + t("knowledge_publication_job")
                + " j ON j.id=r.job_id JOIN " + t("knowledge_publication") + " p ON p.id=r.publication_id " + probeJoin
                + "LEFT JOIN LATERAL (SELECT max(c.created_at) last_cleanup_at FROM " + t("knowledge_publication_job")
                + " c WHERE c.publication_id=r.publication_id AND c.kind='CLEANUP' AND ("
                + "c.cleanup_target->'indexRunIds' @> jsonb_build_array(r.id::text) OR EXISTS(SELECT FROM "
                + t("knowledge_publication_run")
                + " cr WHERE cr.job_id=c.id AND cr.verification_receipt->'targetIndexRunIds' @> jsonb_build_array(r.id::text)))) history ON true "
                + "WHERE j.kind='INDEX' AND r.status IN ('FAILED','EXPIRED','CANCELLED','VERIFIED','SUCCEEDED') AND r.last_lease_until<clock_timestamp()-interval '10 minutes' "
                + "AND NOT(p.status='ACTIVE' AND p.accepted_run_id=r.id) AND NOT EXISTS(SELECT FROM "
                + t("knowledge_publication_job")
                + " live WHERE live.publication_id=p.id AND live.status IN ('QUEUED','RUNNING','RETRY_WAIT','WAITING_GATE'))"
                + cursor + excluded
                + " ORDER BY r.publication_id," + runOrder + ") candidates ORDER BY publication_id LIMIT ?",
                (r, n) -> new OrphanNamespace(r.getObject("publication_id", UUID.class),
                        r.getObject("id", UUID.class), r.getObject("job_id", UUID.class)), args.toArray());
    }

    /** A positive external probe is only a hint; current DB eligibility wins after the probe. */
    public boolean enqueueOrphanCleanup(OrphanNamespace hint) {
        return tx(() -> {
            var j = lock(hint.jobId());
            if (j == null || !"INDEX".equals(j.get("kind"))
                    || !hint.publicationId().equals(id(j.get("publication_id")))) {
                return false;
            }
            UUID pub = hint.publicationId(), run = hint.runId();
            if (repo.jdbc().queryForObject("SELECT count(*) FROM " + t("knowledge_publication_job")
                    + " WHERE publication_id=? AND status IN ('QUEUED','RUNNING','RETRY_WAIT','WAITING_GATE')",
                    Long.class, pub) > 0) {
                return false;
            }
            var eligible = repo.jdbc().query("SELECT r.last_lease_until<clock_timestamp()-interval '10 minutes' "
                    + "AND r.status IN ('FAILED','EXPIRED','CANCELLED','VERIFIED','SUCCEEDED') "
                    + "AND NOT(p.status='ACTIVE' AND p.accepted_run_id=r.id) FROM "
                    + t("knowledge_publication_run") + " r JOIN " + t("knowledge_publication")
                    + " p ON p.id=r.publication_id WHERE r.id=? AND r.job_id=? AND p.id=?",
                    (r, n) -> r.getBoolean(1), run, hint.jobId(), pub);
            if (eligible.size() != 1 || !eligible.get(0)) {
                return false;
            }
            enqueueCleanup(pub, List.of(run));
            return true;
        });
    }
}
