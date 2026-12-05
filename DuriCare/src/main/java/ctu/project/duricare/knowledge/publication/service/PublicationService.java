package ctu.project.duricare.knowledge.publication.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.knowledge.governance.dto.GovernanceDtos;
import ctu.project.duricare.knowledge.governance.entity.RevisionStatus;
import ctu.project.duricare.knowledge.governance.exception.GovernanceException;
import ctu.project.duricare.knowledge.governance.repository.GovernanceSchemaCheck;
import ctu.project.duricare.knowledge.governance.repository.GovernanceWorkflowSchema;
import ctu.project.duricare.knowledge.governance.repository.KnowledgeChunkRepository;
import ctu.project.duricare.knowledge.governance.repository.KnowledgeRevisionRepository;
import ctu.project.duricare.knowledge.governance.service.GovernanceValidation;
import ctu.project.duricare.knowledge.governance.service.OriginService;
import ctu.project.duricare.knowledge.publication.config.PublicationConfig;
import ctu.project.duricare.knowledge.publication.exception.PublicationException;
import ctu.project.duricare.knowledge.publication.repository.PublicationRepository;
import ctu.project.duricare.knowledge.publication.repository.PublicationSchema;

import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Detail;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Event;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Fingerprint;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Head;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Job;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.JobDetail;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.OperationReceipt;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Page;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.PublishRequest;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Receipt;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.RetryRequest;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Summary;
import static ctu.project.duricare.knowledge.publication.service.PublicationCanonical.encode;
import static ctu.project.duricare.knowledge.publication.service.PublicationCanonical.hash;
import static ctu.project.duricare.knowledge.publication.service.PublicationCanonical.object;

@Service
@Transactional
public class PublicationService implements IPublicationService {
    private final PublicationRepository repo;
    private final CurrentUserContext context;
    private final PublicationConfig config;
    private final PublicationSchema schema;
    private final GovernanceSchemaCheck governance;
    private final GovernanceWorkflowSchema workflow;
    private final KnowledgeRevisionRepository revisions;
    private final KnowledgeChunkRepository chunks;
    private final Clock clock;

    public PublicationService(PublicationRepository repo, CurrentUserContext context, PublicationConfig config,
            PublicationSchema schema, GovernanceSchemaCheck governance, GovernanceWorkflowSchema workflow,
            KnowledgeRevisionRepository revisions, KnowledgeChunkRepository chunks,
            @Qualifier("knowledgeGovernanceClock") Clock clock) {
        this.repo = repo;
        this.context = context;
        this.config = config;
        this.schema = schema;
        this.governance = governance;
        this.workflow = workflow;
        this.revisions = revisions;
        this.chunks = chunks;
        this.clock = clock;
    }

    private Long actor() {
        var identity = context.getCurrentUser();
        if (identity.systemInvocation() || identity.role() != Role.ADMIN || identity.farmId() != null) {
            throw new ForbiddenException();
        }
        var accounts = repo.jdbc().query(
                "SELECT id,enabled,role,farm_id FROM " + repo.table("app_user") + " WHERE email=? FOR SHARE",
                (r, n) -> new Object[]{r.getLong(1), r.getBoolean(2), r.getString(3), r.getObject(4)},
                identity.email());
        if (accounts.isEmpty() || !Boolean.TRUE.equals(accounts.get(0)[1]) || !"ADMIN".equals(accounts.get(0)[2])
                || accounts.get(0)[3] != null) {
            throw new ForbiddenException();
        }
        config.requireApi();
        schema.requireReady();
        governance.requireReady();
        workflow.requireReady();
        return (Long) accounts.get(0)[0];
    }

    private static void version(Long value) {
        if (value == null || value < 0 || value > 9007199254740991L) {
            throw PublicationException.invalid();
        }
    }

    private static String reason(String value) {
        if (value == null || value.strip().isEmpty() || value.strip().length() > 4000) {
            throw PublicationException.invalid();
        }
        String result = value.strip();
        encode(result);
        return result;
    }

    private static void expected(Head h, Long version) {
        version(version);
        if (h.version() != version) {
            throw PublicationException.conflict("stale_version");
        }
    }

    private String requestHash(String op, UUID target, Map<String, Object> request) {
        return hash("DURI-PUB-REQUEST-1\n" + encode(object("operation", op, "targetId", target, "request", request)));
    }

    private Receipt replay(Long actor, UUID key, String digest) {
        if (key == null) {
            throw PublicationException.invalid();
        }
        repo.advisory(actor, key);
        var receipt = repo.operation(actor, key, true);
        if (receipt == null) {
            return null;
        }
        if (!digest.equals(repo.requestHash(actor, key))) {
            throw PublicationException.conflict("idempotency_key_reused");
        }
        return receipt.response().replay();
    }

    public Head head(UUID source) {
        actor();
        repo.source(source, false);
        return repo.head(source, false);
    }

    private OriginService origins;

    @Autowired
    public void configureOrigins(OriginService origins) {
        this.origins = origins;
    }

    public Receipt publish(UUID source, PublishRequest request) {
        Long actor = actor();
        if (request == null || request.revisionId() == null || !Boolean.TRUE.equals(request.disclosureConfirmed())) {
            throw PublicationException.invalid();
        }
        version(request.version());
        version(request.revisionVersion());
        String reason = reason(request.reason());
        String digest = requestHash("PUBLISH", source,
                object("version", request.version(), "revisionId", request.revisionId(), "revisionVersion",
                        request.revisionVersion(), "reason", reason, "disclosureConfirmed", true));
        var replay = replay(actor, request.requestId(), digest);
        if (replay != null) {
            return replay;
        }
        var s = repo.source(source, true);
        var r = revisions.findById(request.revisionId()).orElseThrow(PublicationException::missing);
        // Source lock serializes the integrated governance writer; refresh revision after lock.
        repo.jdbc().queryForList("SELECT id FROM " + repo.table("knowledge_source_revision") + " WHERE id=? FOR UPDATE",
                r.getId());
        var h = repo.head(source, true);
        expected(h, request.version());
        if (!request.revisionVersion().equals(r.getVersion())) {
            throw PublicationException.conflict("stale_version");
        }
        if (!r.getSourceId().equals(source)) {
            throw PublicationException.missing();
        }
        if (h.activePublicationId() != null
                && repo.summary(h.activePublicationId(), false).revisionId().equals(r.getId())) {
            throw PublicationException.conflict("already_active");
        }
        if (h.pendingPublicationId() != null) {
            throw PublicationException.conflict("pending_publication_exists");
        }
        var ds = repo.jdbc().queryForList(
                "SELECT d.*,a.status AS assignment_status,a.revision_id AS assignment_revision,a.reviewer_user_id AS assignment_reviewer FROM "
                        + repo.table("knowledge_review_decision") + " d JOIN "
                        + repo.table("knowledge_review_assignment")
                        + " a ON a.id=d.assignment_id WHERE d.revision_id=?",
                r.getId());
        if (!r.getId().equals(s.revisionId()) || r.getStatus() != RevisionStatus.APPROVED
                || !"DURI-1B-v1".equals(r.getTierPolicyVersion()) || ds.size() != 1) {
            throw new PublicationException(400, "publication_ineligible");
        }
        var d = ds.get(0);
        String tier = (String) d.get("assessed_tier");
        if (!"APPROVED".equals(d.get("outcome")) || !"COMPLETED".equals(d.get("assignment_status"))
                || !r.getId().equals(d.get("assignment_revision"))
                || !Objects.equals(d.get("reviewer_user_id"), d.get("assignment_reviewer"))
                || Objects.equals(d.get("reviewer_user_id"), s.owner())
                || !Set.of("A", "B", "C", "D", "E").contains(tier == null ? "" : tier)
                || !Boolean.TRUE.equals(d.get("checked_source")) || !Boolean.TRUE.equals(d.get("checked_faithfulness"))
                || !Boolean.TRUE.equals(d.get("checked_applicability"))
                || !Boolean.FALSE.equals(d.get("conflict_of_interest_declared")) || d.get("tier_rationale") == null
                || d.get("tier_rationale").toString().isBlank()) {
            throw new PublicationException(400, "publication_ineligible");
        }
        var cs = chunks.findByRevisionIdOrderByPosition(r.getId());
        var input = cs.stream()
                .map(c -> new GovernanceDtos.Chunk(c.getChunkId(), c.getTitle(), c.getTopic(), c.getStage(),
                        c.getContent(), c.getOriginalExcerpt(), c.getLocator(), c.getApplicabilityNotes(),
                        c.getMeasurementNotes()))
                .toList();
        try {
            if (origins != null) {
                origins.requireSubmission(r);
            }
            GovernanceValidation.submission(r.getMetadata(), input, clock, origins != null && origins.expanded());
        } catch (GovernanceException failure) {
            throw new PublicationException(400, "publication_ineligible");
        }
        if (cs.isEmpty() || cs.size() > 20) {
            throw new PublicationException(400, "publication_ineligible");
        }
        var projected = new ArrayList<Map<String, Object>>();
        var ids = new HashSet<UUID>();
        for (int i = 0; i < cs.size(); i++) {
            var c = cs.get(i);
            if (c.getPosition() != i || !ids.add(c.getChunkId())) {
                throw new PublicationException(400, "publication_ineligible");
            }
            projected.add(object("chunkId", c.getChunkId(), "position", i, "chunkTitle", c.getTitle(), "topic",
                    c.getTopic().name(), "stage", c.getStage() == null ? null : c.getStage().name(), "content",
                    c.getContent(), "locator", c.getLocator()));
        }
        var m = r.getMetadata();
        // The frozen publication wire schema requires a literal http(s):// prefix.
        // Preserve approved text exactly; reject a nonconforming projection instead of rewriting it.
        if (m.sourceUrl() != null && !(m.sourceUrl().startsWith("http://") || m.sourceUrl().startsWith("https://"))) {
            throw new PublicationException(400, "publication_ineligible");
        }
        var manifest = object("sourceId", source, "revisionId", r.getId(), "revisionNumber", r.getRevisionNumber(),
                "sourceTitle", m.title(), "sourceUrl", m.sourceUrl(), "year", m.year(), "edition", m.edition(),
                "assessedTier", tier, "tierPolicyVersion", r.getTierPolicyVersion(), "chunks", projected);
        var approval = object("sourceId", source, "revisionId", r.getId(), "revisionNumber", r.getRevisionNumber(),
                "approvedRevisionVersion", r.getVersion(), "decisionId", d.get("id"), "assignmentId",
                d.get("assignment_id"), "reviewerUserId", d.get("reviewer_user_id"), "contributorUserId", s.owner(),
                "policyVersion", r.getTierPolicyVersion(), "assessedTier", tier, "checkedSource", true,
                "checkedFaithfulness", true, "checkedApplicability", true, "conflictOfInterestDeclared", false);
        UUID id = UUID.randomUUID();
        Instant now = clock.instant();
        var fingerprint = PublicationConfig.projection(config.fingerprint());
        repo.insertPublication(id, source, r.getId(), r.getRevisionNumber(), h.generation() + 1, r.getVersion(),
                (UUID) d.get("id"), tier, approval, manifest, fingerprint, actor, reason, cs.size(), now);
        if (origins != null) {
            origins.publish(id, r, (UUID) d.get("id"));
        }
        repo.enqueue(id, "INDEX", null, null, now);
        var next = new Head(source, h.version() + 1, h.generation() + 1, h.activePublicationId(), id, now);
        repo.head(next);
        var receipt = new Receipt(request.requestId(), "PUBLISH", now, false, next, repo.summary(id, false),
                repo.latest(id, "INDEX"));
        repo.event(receipt, actor, digest, null, "REQUESTED", 202, reason);
        return receipt;
    }

    private Receipt mutate(UUID target, RetryRequest request, String op) {
        Long actor = actor();
        if (request == null) {
            throw PublicationException.invalid();
        }
        version(request.version());
        String reason = reason(request.reason());
        String digest = requestHash(op, target, object("version", request.version(), "reason", reason));
        var replay = replay(actor, request.requestId(), digest);
        if (replay != null) {
            return replay;
        }
        UUID pub = "RETRY_CLEANUP".equals(op) ? repo.publicationForJob(target) : target;
        UUID source = repo.sourceForPublication(pub);
        repo.source(source, true);
        var h = repo.head(source, true);
        expected(h, request.version());
        var p = repo.summary(pub, true);
        Job job = null;
        Instant now = clock.instant();
        if (op.equals("REVOKE")) {
            if (p.status().equals("REVOKED")) {
                throw PublicationException.conflict("already_revoked");
            }
            repo.jdbc().update("UPDATE " + repo.table("knowledge_publication_job")
                    + " SET status='CANCELLED',fence=fence+1,lease_owner=null,lease_until=null,current_run_id=null,updated_at=? WHERE publication_id=? AND kind='INDEX' AND status IN ('QUEUED','RUNNING','RETRY_WAIT','WAITING_GATE')",
                    Timestamp.from(now), pub);
            // Foundation has no runs; worker bridge seals cancelled in-flight runs.
            // This precedes cleanup enqueue and preserves every receipt/snapshot.
            if (repo.jdbc().queryForObject("SELECT count(*) FROM " + repo.table("knowledge_publication_run")
                    + " WHERE publication_id=? AND status IN ('RUNNING','VERIFIED')", Long.class, pub) > 0) {
                repo.jdbc().update("UPDATE " + repo.table("knowledge_publication_run")
                        + " SET status='CANCELLED',finished_at=coalesce(finished_at,clock_timestamp()),error_code='CANCELLED' WHERE publication_id=? AND status IN ('RUNNING','VERIFIED')",
                        pub);
            }
            repo.jdbc().update(
                    "UPDATE " + repo.table("knowledge_publication") + " SET status='REVOKED',revoked_at=? WHERE id=?",
                    Timestamp.from(now), pub);
            // Deletion is deferred; exact INDEX namespaces are resolved at cleanup claim.
            if (repo.jdbc().queryForObject(
                    "SELECT count(*) FROM " + repo.table("knowledge_publication_run") + " WHERE publication_id=?",
                    Long.class, pub) > 0) {
                // Source/head/publication locks serialize this with orphan reconciliation.
                // Hand off only unleased cleanup; running work conflicts and rolls back.
                repo.handoffPendingCleanup(pub, now);
                job = repo.enqueue(pub, "CLEANUP", null,
                        PublicationJson.writeValueAsString(object("publicationId", pub, "indexRunIds", null)), now);
            }
        } else {
            boolean cleanup = op.equals("RETRY_CLEANUP");
            var old = cleanup ? repo.job(target, true) : repo.latest(pub, "INDEX");
            if (!old.status().equals("FAILED") || !old.kind().equals(cleanup ? "CLEANUP" : "INDEX")
                    || (!cleanup && !p.status().equals("PENDING")) || (cleanup && p.status().equals("ACTIVE"))) {
                throw PublicationException.conflict("invalid_state");
            }
            if (!cleanup
                    && !repo.document(pub, "fingerprint").equals(Projection.fingerprintMap(config.fingerprint()))) {
                throw PublicationException.conflict("fingerprint_changed");
            }
            if (cleanup) {
                if (repo.jdbc().queryForObject("SELECT count(*) FROM " + repo.table("knowledge_publication_job")
                        + " WHERE publication_id=? AND status IN ('QUEUED','RUNNING','RETRY_WAIT','WAITING_GATE')",
                        Long.class, pub) > 0) {
                    throw PublicationException.conflict("live_job_exists");
                }
            } else {
                repo.handoffPendingCleanup(pub, now);
            }
            String cleanupTarget = cleanup
                    ? repo.one("SELECT cleanup_target::text FROM " + repo.table("knowledge_publication_job")
                            + " WHERE id=?", (r, n) -> r.getString(1), target)
                    : null;
            job = repo.enqueue(pub, old.kind(), old.id(), cleanupTarget, now);
        }
        var next = new Head(source, h.version() + 1, h.generation(),
                op.equals("REVOKE") && pub.equals(h.activePublicationId()) ? null : h.activePublicationId(),
                op.equals("REVOKE") && pub.equals(h.pendingPublicationId()) ? null : h.pendingPublicationId(), now);
        repo.head(next);
        var receipt = new Receipt(request.requestId(), op, now, false, next, repo.summary(pub, false), job);
        repo.event(receipt, actor, digest, p.status(), op.equals("REVOKE") ? "REVOKED" : "RETRY_REQUESTED",
                op.equals("REVOKE") ? 200 : 202, reason);
        return receipt;
    }

    // JSON comparison preserves integer value types on both sides.
    private static final class Projection {
        static Map<String, Object> fingerprintMap(Fingerprint f) {
            return PublicationRepository.map(PublicationJson.writeValueAsString(PublicationConfig.projection(f)));
        }
    }

    public Receipt retry(UUID pub, RetryRequest r) {
        return mutate(pub, r, "RETRY_INDEX");
    }

    public Receipt revoke(UUID pub, RetryRequest r) {
        return mutate(pub, r, "REVOKE");
    }

    public Receipt retryCleanup(UUID job, RetryRequest r) {
        return mutate(job, r, "RETRY_CLEANUP");
    }

    public Page<Summary> publications(int page, int size, UUID source, String status) {
        actor();
        if (source != null) {
            repo.source(source, false);
        }
        return repo.publications(page, size, source, status);
    }

    public Detail detail(UUID id) {
        actor();
        var p = repo.summary(id, false);
        return new Detail(repo.head(p.sourceId(), false), p, repo.document(id, "manifest"),
                PublicationJson.convertValue(repo.document(id, "fingerprint"), Fingerprint.class),
                repo.one("SELECT accepted_run_id FROM " + repo.table("knowledge_publication") + " WHERE id=?",
                        (r, n) -> r.getObject(1, UUID.class), id),
                repo.jobs(id, 0, 20, null, null));
    }

    public Page<Job> jobs(UUID id, int page, int size, String kind, String status) {
        actor();
        repo.summary(id, false);
        return repo.jobs(id, page, size, kind, status);
    }

    public JobDetail job(UUID id, int page, int size) {
        actor();
        var j = repo.job(id, false);
        var p = repo.summary(j.publicationId(), false);
        var cleanup = repo.one(
                "SELECT cleanup_target::text FROM " + repo.table("knowledge_publication_job") + " WHERE id=?",
                (r, n) -> r.getString(1), id);
        return new JobDetail(repo.head(p.sourceId(), false), j, PublicationRepository.map(cleanup),
                repo.runs(id, page, size));
    }

    public Page<Event> events(UUID id, int page, int size) {
        actor();
        repo.summary(id, false);
        return repo.events(id, page, size);
    }

    public OperationReceipt operation(UUID request) {
        Long actor = actor();
        return repo.operation(actor, request, false);
    }
}
