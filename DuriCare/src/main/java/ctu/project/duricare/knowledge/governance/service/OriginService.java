package ctu.project.duricare.knowledge.governance.service;

import java.sql.Timestamp;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.knowledge.governance.dto.GovernanceDtos;
import ctu.project.duricare.knowledge.governance.dto.OriginDeclaration;
import ctu.project.duricare.knowledge.governance.entity.KnowledgeReviewDecision;
import ctu.project.duricare.knowledge.governance.entity.KnowledgeSourceRevision;
import ctu.project.duricare.knowledge.governance.entity.RevisionStatus;
import ctu.project.duricare.knowledge.governance.exception.GovernanceException;
import ctu.project.duricare.knowledge.publication.service.PublicationCanonical;
import ctu.project.duricare.knowledge.publication.service.PublicationJson;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeCitationSnapshot;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeProvenance;

/** Companion writes participate in the caller's governance transaction and row locks. */
@Service
public class OriginService {
    private final JdbcTemplate jdbc;
    private final String schema;

    public OriginService(JdbcTemplate jdbc,
            @Value("${spring.jpa.properties.hibernate.default_schema:public}") String schema) {
        if (!schema.matches("[a-z_][a-z0-9_]{0,62}")) {
            throw new IllegalArgumentException("Invalid schema");
        }
        this.jdbc = jdbc;
        this.schema = schema;
    }

    public boolean expanded() {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=? AND c.relkind='r' AND c.relname IN ('knowledge_revision_origin','knowledge_decision_origin','knowledge_publication_origin','knowledge_origin_legacy_publication')",
                Integer.class, schema);
        if (Objects.equals(count, 0)) {
            return false;
        }
        if (!Objects.equals(count, 4)) {
            throw new GovernanceException(503, "origin_schema_not_ready");
        }
        return true;
    }

    private String table(String name) {
        return schema + "." + name;
    }

    public OriginDeclaration declaration(UUID revision) {
        if (!expanded()) {
            return null;
        }
        var rows = jdbc.queryForList(
                "SELECT declaration::text FROM " + table("knowledge_revision_origin") + " WHERE revision_id=?",
                revision);
        return rows.isEmpty()
                ? null
                : OriginDeclaration.parse(PublicationJson.readTree(rows.get(0).get("declaration").toString()));
    }

    public void save(KnowledgeSourceRevision revision, JsonNode supplied) {
        if (!expanded()) {
            if (supplied != null && !supplied.isNull()) {
                throw new GovernanceException(503, "origin_schema_not_ready");
            }
            return;
        }
        var value = supplied == null ? declaration(revision.getId()) : OriginDeclaration.parse(supplied);
        if (value == null) {
            jdbc.update("DELETE FROM " + table("knowledge_revision_origin") + " WHERE revision_id=?", revision.getId());
            return;
        }
        validateExpert(value);
        writeDeclaration(revision, value);
    }

    private void writeDeclaration(KnowledgeSourceRevision revision, OriginDeclaration value) {
        String publicJson = PublicationJson.writeValueAsString(value.publicProjection());
        jdbc.update("INSERT INTO " + table("knowledge_revision_origin")
                + " (revision_id,draft_save_sequence,metadata_hash,public_origin,origin_hash,declaration,updated_at) VALUES (?,?,?,?::jsonb,?,?::jsonb,?) ON CONFLICT (revision_id) DO UPDATE SET draft_save_sequence=EXCLUDED.draft_save_sequence,metadata_hash=EXCLUDED.metadata_hash,public_origin=EXCLUDED.public_origin,origin_hash=EXCLUDED.origin_hash,declaration=EXCLUDED.declaration,updated_at=EXCLUDED.updated_at",
                revision.getId(), revision.getDraftSaveSequence(), metadataHash(revision), publicJson,
                value.originHash(), PublicationJson.writeValueAsString(value), Timestamp.from(revision.getUpdatedAt()));
    }

    private void validateExpert(OriginDeclaration value) {
        if (value.originalExpertUserId() == null) {
            return;
        }
        Boolean valid = jdbc.queryForObject("SELECT EXISTS(SELECT FROM " + table("app_user") + " u JOIN "
                + table("expert_profile")
                + " p ON p.user_id=u.id WHERE u.id=? AND u.enabled AND u.role='EXPERT' AND u.farm_id IS NULL AND p.verification_status='VERIFIED')",
                Boolean.class, value.originalExpertUserId());
        if (!Boolean.TRUE.equals(valid)) {
            throw OriginDeclaration.invalid("origin.originalExpertUserId");
        }
    }

    public String metadataHash(KnowledgeSourceRevision revision) {
        return jdbc.queryForObject("SELECT encode(sha256(convert_to(?::jsonb::text,'UTF8')),'hex')", String.class,
                PublicationJson.writeValueAsString(revision.getMetadata()));
    }

    public void requireSubmission(KnowledgeSourceRevision revision) {
        if (!expanded()) {
            return;
        }
        validateExpert(requireBoundDeclaration(revision));
    }

    private OriginDeclaration requireBoundDeclaration(KnowledgeSourceRevision revision) {
        var value = declaration(revision.getId());
        if (value == null) {
            throw OriginDeclaration.invalid("origin");
        }
        value.requireSubmission();
        Boolean current = jdbc.queryForObject(
                "SELECT EXISTS(SELECT FROM " + table("knowledge_revision_origin")
                        + " WHERE revision_id=? AND draft_save_sequence=? AND metadata_hash=? AND origin_hash=?)",
                Boolean.class, revision.getId(), revision.getDraftSaveSequence(), metadataHash(revision),
                value.originHash());
        if (!Boolean.TRUE.equals(current)) {
            throw GovernanceException.conflict("origin_changed");
        }
        return value;
    }

    public void copy(KnowledgeSourceRevision from, KnowledgeSourceRevision to) {
        var value = declaration(from.getId());
        // A historical account mapping is copied as unconfirmed evidence. The owner can
        // correct it even if the original expert is now suspended. Submit revalidates it.
        if (value != null) {
            writeDeclaration(to, value.copiedProposal());
        }
    }

    public void review(KnowledgeSourceRevision revision, KnowledgeReviewDecision decision,
            GovernanceDtos.DecisionRequest request) {
        if (!expanded()) {
            return;
        }
        var value = requireBoundDeclaration(revision);
        if (Objects.equals(value.originalExpertUserId(), decision.getReviewerUserId())) {
            throw new ForbiddenException();
        }
        if (decision.getOutcome() != RevisionStatus.APPROVED) {
            return;
        }
        // Suspension does not prevent an independent negative finding. Current
        // author eligibility remains mandatory for approval and publication.
        validateExpert(value);
        if (!Boolean.TRUE.equals(request.checkedOrigin())
                || !Objects.equals(request.originHash(), value.originHash())) {
            throw GovernanceException.conflict("origin_changed");
        }
        jdbc.update(
                "INSERT INTO " + table("knowledge_decision_origin")
                        + " (decision_id,revision_id,origin_hash,checked_origin,reviewed_at) VALUES (?,?,?,true,?)",
                decision.getId(), revision.getId(), value.originHash(), Timestamp.from(decision.getDecidedAt()));
    }

    public void requireIndependentReviewer(UUID revision, Long reviewer) {
        var value = declaration(revision);
        if (value != null && Objects.equals(value.originalExpertUserId(), reviewer)) {
            throw new GovernanceException(400, "invalid_reviewer");
        }
    }

    public void publish(UUID publication, KnowledgeSourceRevision revision, UUID decision) {
        if (!expanded()) {
            return;
        }
        requireSubmission(revision);
        int inserted = jdbc.update("INSERT INTO " + table("knowledge_publication_origin")
                + " (publication_id,revision_id,decision_id,manifest_hash,public_origin,origin_hash,created_at) SELECT p.id,p.revision_id,d.decision_id,p.manifest_hash,r.public_origin,r.origin_hash,p.requested_at FROM "
                + table("knowledge_publication") + " p JOIN " + table("knowledge_revision_origin")
                + " r ON r.revision_id=p.revision_id JOIN " + table("knowledge_decision_origin")
                + " d ON d.revision_id=r.revision_id AND d.origin_hash=r.origin_hash WHERE p.id=? AND d.decision_id=?",
                publication, decision);
        if (inserted != 1) {
            throw GovernanceException.conflict("origin_changed");
        }
    }

    public String reviewStatus(UUID revision) {
        if (!expanded()) {
            return "LEGACY";
        }
        if (declaration(revision) == null) {
            String status = jdbc.queryForObject(
                    "SELECT status FROM " + table("knowledge_source_revision") + " WHERE id=?", String.class, revision);
            return "DRAFT".equals(status) ? "DRAFT" : "LEGACY";
        }
        Boolean reviewed = jdbc.queryForObject(
                "SELECT EXISTS(SELECT FROM " + table("knowledge_decision_origin") + " WHERE revision_id=?)",
                Boolean.class, revision);
        return Boolean.TRUE.equals(reviewed) ? "REVIEWED" : "DRAFT";
    }

    public KnowledgeCitationSnapshot publicSnapshot(KnowledgeProvenance ref, Map<String, Object> manifest,
            Map<String, Object> origin, String hash) {
        return new KnowledgeCitationSnapshot(ref, (String) manifest.get("sourceTitle"),
                (String) manifest.get("assessedTier"),
                manifest.get("year") == null ? null : ((Number) manifest.get("year")).intValue(),
                (String) manifest.get("sourceUrl"),
                origin == null ? "UNDETERMINED" : (String) origin.get("originClass"),
                origin == null ? "UNKNOWN" : (String) origin.get("authorState"),
                origin == null ? null : (String) origin.get("publicAuthorName"),
                origin == null ? "LEGACY_UNDETERMINED" : "REVIEWED", hash);
    }
}
