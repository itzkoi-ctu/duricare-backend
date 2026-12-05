package ctu.project.duricare.knowledge.publication.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import ctu.project.duricare.knowledge.publication.exception.PublicationException;
import ctu.project.duricare.knowledge.publication.service.PublicationCanonical;
import ctu.project.duricare.knowledge.publication.service.PublicationJson;

import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Event;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Head;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Job;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.OperationReceipt;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Page;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Receipt;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Run;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Summary;

/**
 * Qualified, bounded PG queries. All writes use the service transaction / DB guards.
 */
@Repository
public class PublicationRepository {
    private final JdbcTemplate jdbc;
    private final String schema;

    public PublicationRepository(JdbcTemplate jdbc,
            @Value("${spring.jpa.properties.hibernate.default_schema:public}") String schema) {
        if (!schema.matches("[a-z_][a-z0-9_]{0,62}")) {
            throw new IllegalArgumentException("Invalid publication schema");
        }
        this.jdbc = jdbc;
        this.schema = schema;
    }

    public String schema() {
        return schema;
    }

    public JdbcTemplate jdbc() {
        return jdbc;
    }

    public String table(String name) {
        return schema + "." + name;
    }

    public <T> T one(String sql, RowMapper<T> mapper, Object... args) {
        var rows = jdbc.query(sql, mapper, args);
        if (rows.isEmpty()) {
            throw PublicationException.missing();
        }
        return rows.get(0);
    }

    public record Source(UUID id, UUID revisionId, Long owner) {
    }

    public Source source(UUID id, boolean lock) {
        return one(
                "SELECT id,latest_revision_id,owner_user_id FROM " + table("knowledge_source") + " WHERE id=?"
                        + (lock ? " FOR UPDATE" : ""),
                (r, n) -> new Source(r.getObject(1, UUID.class), r.getObject(2, UUID.class), r.getLong(3)), id);
    }

    public UUID sourceForPublication(UUID id) {
        return one("SELECT source_id FROM " + table("knowledge_publication") + " WHERE id=?",
                (r, n) -> r.getObject(1, UUID.class), id);
    }

    public UUID publicationForJob(UUID id) {
        return one("SELECT publication_id FROM " + table("knowledge_publication_job") + " WHERE id=?",
                (r, n) -> r.getObject(1, UUID.class), id);
    }

    static Instant time(ResultSet r, String column) throws SQLException {
        var t = r.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }

    public Head head(UUID source, boolean lock) {
        var found = jdbc.query(
                "SELECT * FROM " + table("knowledge_publication_head") + " WHERE source_id=?"
                        + (lock ? " FOR UPDATE" : ""),
                (r, n) -> new Head(source, r.getLong("version"), r.getLong("generation"),
                        r.getObject("active_publication_id", UUID.class),
                        r.getObject("pending_publication_id", UUID.class), time(r, "updated_at")),
                source);
        return found.isEmpty() ? new Head(source, 0, 0, null, null, null) : found.get(0);
    }

    public void head(Head h) {
        jdbc.update("INSERT INTO " + table("knowledge_publication_head")
                + "(source_id,version,generation,active_publication_id,pending_publication_id,updated_at) VALUES (?,?,?,?,?,?) ON CONFLICT(source_id) DO UPDATE SET version=excluded.version,generation=excluded.generation,active_publication_id=excluded.active_publication_id,pending_publication_id=excluded.pending_publication_id,updated_at=excluded.updated_at",
                h.sourceId(), h.version(), h.generation(), h.activePublicationId(), h.pendingPublicationId(),
                Timestamp.from(h.updatedAt()));
    }

    String summarySelect() {
        return "SELECT p.*,(SELECT j.id FROM " + table("knowledge_publication_job")
                + " j WHERE j.publication_id=p.id ORDER BY j.created_at DESC,j.id DESC LIMIT 1) AS latest_job_id FROM "
                + table("knowledge_publication") + " p";
    }

    public Summary summary(ResultSet r, int n) throws SQLException {
        var manifest = map(r.getString("manifest"));
        return new Summary(r.getObject("id", UUID.class), r.getObject("source_id", UUID.class),
                r.getObject("revision_id", UUID.class), r.getInt("revision_number"), r.getLong("generation"),
                r.getString("status"), (String) manifest.get("sourceTitle"), r.getString("assessed_tier"),
                r.getInt("chunk_count"), r.getString("manifest_hash"), time(r, "requested_at"), time(r, "activated_at"),
                time(r, "revoked_at"), r.getObject("latest_job_id", UUID.class));
    }

    public Summary summary(UUID id, boolean lock) {
        return one(summarySelect() + " WHERE p.id=?" + (lock ? " FOR UPDATE OF p" : ""), this::summary, id);
    }

    public Job job(ResultSet r, int n) throws SQLException {
        return new Job(r.getObject("id", UUID.class), r.getObject("publication_id", UUID.class), r.getString("kind"),
                r.getString("status"), r.getString("phase"), r.getLong("claim_count"), r.getInt("max_claims"),
                time(r, "next_attempt_at"), time(r, "created_at"), time(r, "updated_at"), r.getString("error_code"));
    }

    public Job job(UUID id, boolean lock) {
        return one("SELECT * FROM " + table("knowledge_publication_job") + " WHERE id=?" + (lock ? " FOR UPDATE" : ""),
                this::job, id);
    }

    public Job latest(UUID pub, String kind) {
        return one(
                "SELECT * FROM " + table("knowledge_publication_job")
                        + " WHERE publication_id=? AND kind=? ORDER BY created_at DESC,id DESC LIMIT 1 FOR UPDATE",
                this::job, pub, kind);
    }

    public void advisory(Long actor, UUID key) {
        jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtextextended(?,0))", actor + ":" + key);
    }

    public OperationReceipt operation(Long actor, UUID requestId, boolean optional) {
        var found = jdbc.query(
                "SELECT operation,occurred_at,response_status,response_snapshot FROM "
                        + table("knowledge_publication_event") + " WHERE actor_user_id=? AND request_id=?",
                (r, n) -> new OperationReceipt(requestId, r.getString(1), r.getTimestamp(2).toInstant(), r.getInt(3),
                        PublicationJson.readValue(r.getString(4), Receipt.class)),
                actor, requestId);
        if (found.isEmpty()) {
            if (optional) {
                return null;
            }
            throw PublicationException.missing();
        }
        return found.get(0);
    }

    public String requestHash(Long actor, UUID key) {
        return one("SELECT request_fingerprint FROM " + table("knowledge_publication_event")
                + " WHERE actor_user_id=? AND request_id=?", (r, n) -> r.getString(1), actor, key);
    }

    public void insertPublication(UUID id, UUID source, UUID revision, int revisionNumber, long generation,
            long revisionVersion, UUID decision, String tier, Map<String, Object> approval,
            Map<String, Object> manifest, Map<String, Object> fingerprint, Long actor, String reason, int chunkCount,
            Instant now) {
        jdbc.update("INSERT INTO " + table("knowledge_publication")
                + "(id,source_id,revision_id,revision_number,generation,approved_revision_version,decision_id,tier_policy_version,assessed_tier,approval_binding,approval_hash,requested_by,requested_at,request_reason,disclosure_confirmed,projection_version,manifest,manifest_hash,chunk_count,fingerprint,fingerprint_hash,status) VALUES (?,?,?,?,?,?,?,'DURI-1B-v1',?,?::jsonb,?,?,?,?,true,1,?::jsonb,?,?,?::jsonb,?,'PENDING')",
                id, source, revision, revisionNumber, generation, revisionVersion, decision, tier,
                PublicationCanonical.encode(approval),
                PublicationCanonical.hash("DURI-PUB-APPROVAL-1\n" + PublicationCanonical.encode(approval)), actor,
                Timestamp.from(now), reason, PublicationCanonical.encode(manifest),
                PublicationCanonical.hash(PublicationCanonical.encode(manifest)), chunkCount,
                PublicationCanonical.encode(fingerprint),
                PublicationCanonical.hash("DURI-PUB-FINGERPRINT-1\n" + PublicationCanonical.encode(fingerprint)));
    }

    // Caller holds source/head/publication locks in the retry transaction.
    // Preserve the one-live-job invariant by retaining, cancelling, then replacing
    // only unleased cleanup work. Running work is never preempted here.
    public void handoffPendingCleanup(UUID publication, Instant now) {
        var live = jdbc.queryForList("SELECT id,kind,status,lease_owner,lease_until,current_run_id FROM "
                + table("knowledge_publication_job")
                + " WHERE publication_id=? AND status IN ('QUEUED','RUNNING','RETRY_WAIT','WAITING_GATE') ORDER BY id FOR UPDATE",
                publication);
        for (var job : live) {
            if (!"CLEANUP".equals(job.get("kind")) || !Set.of("QUEUED", "RETRY_WAIT").contains(job.get("status"))
                    || job.get("lease_owner") != null || job.get("lease_until") != null
                    || job.get("current_run_id") != null) {
                throw PublicationException.conflict("live_job_exists");
            }
        }
        for (var job : live) {
            int changed = jdbc.update("UPDATE " + table("knowledge_publication_job")
                    + " SET status='CANCELLED',fence=fence+1,next_attempt_at=null,updated_at=? WHERE id=? AND kind='CLEANUP'"
                    + " AND status IN ('QUEUED','RETRY_WAIT') AND lease_owner IS NULL AND lease_until IS NULL AND current_run_id IS NULL",
                    Timestamp.from(now), job.get("id"));
            if (changed != 1) {
                throw PublicationException.conflict("live_job_exists");
            }
        }
        // Job history is retained. The caller's existing ADMIN retry receipt
        // records this atomic handoff; do not forge CANCELLED for a nonexistent run.
    }

    public Job enqueue(UUID publication, String kind, UUID previous, String cleanup, Instant now) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO " + table("knowledge_publication_job")
                + "(id,publication_id,kind,previous_job_id,status,created_at,updated_at,cleanup_target) VALUES (?,?,?,?,'QUEUED',?,?,?::jsonb)",
                id, publication, kind, previous, Timestamp.from(now), Timestamp.from(now), cleanup);
        return job(id, false);
    }

    public void event(Receipt receipt, Long actor, String hash, String previous, String action, int status,
            String reason) {
        jdbc.update("INSERT INTO " + table("knowledge_publication_event")
                + "(id,source_id,publication_id,job_id,actor_kind,actor_user_id,occurred_at,action,previous_status,new_status,reason,request_id,request_fingerprint,operation,response_status,response_snapshot) VALUES (?,?,?,?,'ADMIN',?,?,?,?,?,?,?,?,?,?,?::jsonb)",
                UUID.randomUUID(), receipt.publication().sourceId(), receipt.publication().id(),
                receipt.job() == null ? null : receipt.job().id(), actor, Timestamp.from(receipt.committedAt()), action,
                previous, receipt.publication().status(), reason, receipt.requestId(), hash, receipt.operation(),
                status, PublicationJson.writeValueAsString(receipt));
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> map(String json) {
        return json == null ? null : PublicationJson.readValue(json, Map.class);
    }

    <T> Page<T> page(String select, String count, String suffix, RowMapper<T> mapper, int page, int size,
            Object... filters) {
        if (page < 0 || size < 1 || size > 100) {
            throw new PublicationException(400, "invalid_page");
        }
        long total = Objects.requireNonNull(jdbc.queryForObject(count, Long.class, filters));
        var args = new ArrayList<>(Arrays.asList(filters));
        args.add(size);
        args.add((long) page * size);
        return new Page<>(jdbc.query(select + suffix + " LIMIT ? OFFSET ?", mapper, args.toArray()), page, size, total,
                (int) ((total + size - 1) / size));
    }

    public Page<Summary> publications(int page, int size, UUID source, String status) {
        String where = " WHERE (?::uuid IS NULL OR p.source_id=?) AND (?::text IS NULL OR p.status=?)";
        return page(summarySelect() + where, "SELECT count(*) FROM " + table("knowledge_publication") + " p" + where,
                " ORDER BY p.requested_at DESC,p.id DESC", this::summary, page, size, source, source, status, status);
    }

    public Page<Job> jobs(UUID pub, int page, int size, String kind, String status) {
        String from = " FROM " + table("knowledge_publication_job")
                + " WHERE publication_id=? AND (?::text IS NULL OR kind=?) AND (?::text IS NULL OR status=?)";
        return page("SELECT *" + from, "SELECT count(*)" + from, " ORDER BY created_at DESC,id DESC", this::job, page,
                size, pub, kind, kind, status, status);
    }

    public Page<Run> runs(UUID job, int page, int size) {
        String from = " FROM " + table("knowledge_publication_run") + " WHERE job_id=?";
        return page("SELECT *" + from, "SELECT count(*)" + from, " ORDER BY started_at DESC,id DESC",
                (r, n) -> new Run(r.getObject("id", UUID.class), r.getObject("job_id", UUID.class),
                        r.getObject("publication_id", UUID.class), r.getLong("fence"), r.getString("status"),
                        time(r, "started_at"), time(r, "finished_at"), r.getInt("expected_points"),
                        r.getInt("verified_points"), r.getString("receipt_hash"), r.getString("error_code")),
                page, size, job);
    }

    public Page<Event> events(UUID pub, int page, int size) {
        String from = " FROM " + table("knowledge_publication_event") + " WHERE publication_id=?";
        return page("SELECT *" + from, "SELECT count(*)" + from, " ORDER BY occurred_at DESC,id DESC",
                (r, n) -> new Event(r.getObject("id", UUID.class), r.getObject("publication_id", UUID.class),
                        r.getObject("source_id", UUID.class), r.getObject("job_id", UUID.class),
                        r.getObject("run_id", UUID.class), (Long) r.getObject("actor_user_id"),
                        r.getString("actor_kind"), r.getString("action"), r.getString("reason"), time(r, "occurred_at"),
                        r.getString("previous_status"), r.getString("new_status")),
                page, size, pub);
    }

    public Map<String, Object> document(UUID id, String column) {
        return map(one("SELECT " + column + "::text FROM " + table("knowledge_publication") + " WHERE id=?",
                (r, n) -> r.getString(1), id));
    }
}
