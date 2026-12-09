package ctu.project.duricare.knowledge.retrieval.repository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.knowledge.governance.service.OriginService;
import ctu.project.duricare.knowledge.publication.config.PublicationConfig;
import ctu.project.duricare.knowledge.publication.repository.PublicationRepository;
import ctu.project.duricare.knowledge.publication.repository.PublicationSchema;
import ctu.project.duricare.knowledge.publication.service.PublicationWorkerVerification;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedKnowledgeCandidate;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedPassage;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeCitationSnapshot;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeHit;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeProvenance;

import static ctu.project.duricare.knowledge.publication.service.PublicationCanonical.hash;
import static ctu.project.duricare.knowledge.publication.service.PublicationCanonical.object;

/**
 * Batched authoritative PG reads. Vector text/attribution never becomes a KnowledgeHit.
 */
@Repository
public class GovernedKnowledgeRepository {
    private final PublicationRepository repo;
    private final PublicationSchema schema;
    private final PublicationConfig config;
    private OriginService origins;

    @Autowired
    public void configureOrigins(OriginService origins) {
        this.origins = origins;
    }

    public GovernedKnowledgeRepository(PublicationRepository repo, PublicationSchema schema, PublicationConfig config) {
        this.repo = repo;
        this.schema = schema;
        this.config = config;
    }

    private String t(String name) {
        return repo.table(name);
    }

    public void lockHeads(Collection<KnowledgeProvenance> references) {
        // The source row is stable even before the head exists. UUID text gives the
        // same canonical order as PG UUID byte ordering; never Java UUID signed order.
        var ids = references.stream().map(KnowledgeProvenance::sourceId).distinct()
                .sorted(Comparator.comparing(UUID::toString)).toList();
        for (UUID id : ids) {
            repo.jdbc().queryForList("SELECT id FROM " + t("knowledge_source") + " WHERE id=? FOR SHARE", id);
            repo.jdbc().queryForList(
                    "SELECT source_id FROM " + t("knowledge_publication_head") + " WHERE source_id=? FOR SHARE", id);
        }
    }

    private Map<UUID, Map<String, Object>> active(Collection<UUID> publications) {
        if (publications.isEmpty()) {
            return Map.of();
        }
        schema.requireWorkerReady();
        var ids = publications.stream().distinct().toList();
        if (ids.size() > 64) {
            throw new GovernedEvidence.Rejected();
        }
        String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
        boolean expanded = origins != null && origins.expanded();
        String originColumns = expanded
                ? ",o.public_origin::text origin_public,o.origin_hash origin_hash,l.manifest_hash origin_legacy"
                : "";
        String originJoins = expanded
                ? " LEFT JOIN " + t("knowledge_publication_origin")
                        + " o ON o.publication_id=p.id AND o.manifest_hash=p.manifest_hash LEFT JOIN "
                        + t("knowledge_origin_legacy_publication")
                        + " l ON l.publication_id=p.id AND l.manifest_hash=p.manifest_hash"
                : "";
        // Bound candidate rows before expensive proof checks. INDEX receipt verification already
        // verifies the complete snapshot, approval and fingerprint hashes; do not hash it a second time.
        var rows = repo.jdbc().queryForList("WITH candidates AS MATERIALIZED (SELECT p.*,r.id run_id"
                + originColumns + " FROM "
                + t("knowledge_publication") + " p JOIN " + t("knowledge_publication_head")
                + " h ON h.source_id=p.source_id AND h.active_publication_id=p.id JOIN "
                + t("knowledge_publication_run") + " r ON r.id=p.accepted_run_id AND r.publication_id=p.id JOIN "
                + t("knowledge_publication_job") + " j ON j.id=r.job_id AND j.publication_id=p.id" + originJoins
                + " WHERE p.id IN (" + placeholders
                + ") AND p.status='ACTIVE' AND r.status='SUCCEEDED' AND j.kind='INDEX' AND j.status='SUCCEEDED')"
                + " SELECT p.* FROM candidates p WHERE " + t("kp_receipt_valid") + "(p.run_id)", ids.toArray());
        var result = new HashMap<UUID, Map<String, Object>>();
        for (var p : rows) {
            if (PublicationWorkerVerification.equivalent(PublicationConfig.projection(config.fingerprint()),
                    PublicationRepository.map(p.get("fingerprint").toString()))) {
                result.put((UUID) p.get("id"), p);
            }
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> chunks(Map<String, Object> p) {
        var raw = (List<Map<String, Object>>) PublicationRepository.map(p.get("manifest").toString()).get("chunks");
        // JSONB key iteration order is not DURI-PUB-C14N-1 order.
        return raw.stream()
                .map(c -> (Map<String, Object>) object("chunkId", c.get("chunkId"), "position", c.get("position"),
                        "chunkTitle", c.get("chunkTitle"), "topic", c.get("topic"), "stage", c.get("stage"), "content",
                        c.get("content"), "locator", c.get("locator")))
                .toList();
    }

    private KnowledgeHit hit(Map<String, Object> p, Map<String, Object> c, double score) {
        var m = PublicationRepository.map(p.get("manifest").toString());
        var ref = new KnowledgeProvenance("GOVERNED", (UUID) p.get("id"), (UUID) p.get("run_id"),
                (UUID) p.get("source_id"), (UUID) p.get("revision_id"), ((Number) p.get("revision_number")).intValue(),
                UUID.fromString(c.get("chunkId").toString()), (String) c.get("locator"),
                p.get("manifest_hash").toString(), hash((String) c.get("content")),
                (String) m.get("tierPolicyVersion"));
        String url = (String) m.get("sourceUrl");
        if (url != null && !url.matches("(?i)^https?://.+")) {
            throw new GovernedEvidence.Rejected();
        }
        return new KnowledgeHit(ref.hitId(), (String) c.get("content"), (String) m.get("sourceTitle"),
                KnowledgeEntry.Tier.valueOf((String) m.get("assessedTier")), url, score, 0, 0, ref,
                snapshot(p, m, ref));
    }

    private KnowledgeCitationSnapshot snapshot(Map<String, Object> publication, Map<String, Object> manifest,
            KnowledgeProvenance ref) {
        if (origins == null) {
            return null;
        }
        if (publication.containsKey("origin_legacy") && publication.get("origin_public") == null
                && publication.get("origin_legacy") == null) {
            throw new GovernedEvidence.Rejected();
        }
        var origin = publication.get("origin_public");
        return origins.publicSnapshot(ref, manifest,
                origin == null ? null : PublicationRepository.map(origin.toString()),
                (String) publication.get("origin_hash"));
    }

    public List<KnowledgeHit> validate(List<GovernedKnowledgeCandidate> candidates, GrowthStage stage,
            KnowledgeEntry.Topic topic) {
        var ids = new HashSet<UUID>();
        for (var q : candidates) {
            try {
                ids.add(UUID.fromString(q.payload().get("publicationId").toString()));
            } catch (RuntimeException ignored) {
            }
        }
        var active = active(ids);
        var result = new ArrayList<KnowledgeHit>();
        for (var q : candidates) {
            try {
                if (!Double.isFinite(q.score())) {
                    continue;
                }
                var p = active.get(UUID.fromString(q.payload().get("publicationId").toString()));
                if (p == null) {
                    continue;
                }
                for (var c : chunks(p)) {
                    if (c.get("chunkId").equals(q.payload().get("chunkId"))) {
                        if (stage != null && c.get("stage") != null && !stage.name().equals(c.get("stage"))) {
                            continue;
                        }
                        if (topic != null && !topic.name().equals(c.get("topic"))) {
                            continue;
                        }
                        var h = hit(p, c, q.score());
                        var m = PublicationRepository.map(p.get("manifest").toString());
                        var expected = PublicationWorkerVerification.payload((UUID) p.get("id"), (UUID) p.get("run_id"),
                                ((Number) p.get("generation")).longValue(), m, c, p.get("manifest_hash").toString(),
                                p.get("fingerprint_hash").toString());
                        if (PublicationWorkerVerification
                                .pointId((UUID) p.get("id"), (UUID) p.get("run_id"), h.provenance().chunkId())
                                .equals(q.pointId())
                                && PublicationWorkerVerification.equivalent(expected, q.payload())) {
                            result.add(h);
                        }
                    }
                }
            } catch (IllegalArgumentException | NullPointerException ignored) {
                /* malformed untrusted vector candidate */ }
        }
        return result;
    }

    public Set<KnowledgeProvenance> validReferences(Collection<KnowledgeProvenance> references) {
        var rows = active(references.stream().map(KnowledgeProvenance::publicationId).toList());
        var valid = new HashSet<KnowledgeProvenance>();
        for (var ref : references) {
            var p = rows.get(ref.publicationId());
            if (p == null) {
                continue;
            }
            for (var c : chunks(p)) {
                if (c.get("chunkId").equals(ref.chunkId().toString()) && hit(p, c, 0).provenance().equals(ref)) {
                    valid.add(ref);
                }
            }
        }
        return Set.copyOf(valid);
    }

    public boolean eligible(Collection<KnowledgeProvenance> references) {
        return validReferences(references).containsAll(references);
    }

    public boolean snapshotsMatch(GovernedEvidence evidence) {
        if (evidence.citationSnapshots().isEmpty()) {
            return true;
        }
        var rows = active(evidence.references().stream().map(KnowledgeProvenance::publicationId).toList());
        for (var saved : evidence.citationSnapshots()) {
            var p = rows.get(saved.reference().publicationId());
            if (p == null) {
                return false;
            }
            var current = chunks(p).stream()
                    .filter(c -> saved.reference().chunkId().toString().equals(c.get("chunkId")))
                    .map(c -> hit(p, c, 0).citationSnapshot()).findFirst().orElse(null);
            if (!saved.equals(current)) {
                return false;
            }
        }
        return true;
    }

    public List<KnowledgeCitationSnapshot> historicalSnapshots(Collection<KnowledgeProvenance> references) {
        if (references.isEmpty()) {
            return List.of();
        }
        if (references.size() > 64 || origins == null) {
            throw new GovernedEvidence.Rejected();
        }
        var ids = references.stream().map(KnowledgeProvenance::publicationId).distinct().toList();
        String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
        var rows = repo.jdbc().queryForList("SELECT p.*,p.accepted_run_id run_id FROM " + t("knowledge_publication")
                + " p WHERE p.id IN (" + placeholders + ")", ids.toArray());
        var publications = new HashMap<UUID, Map<String, Object>>();
        rows.forEach(row -> publications.put((UUID) row.get("id"), row));
        var result = new ArrayList<KnowledgeCitationSnapshot>();
        for (var reference : references) {
            var p = publications.get(reference.publicationId());
            if (p == null) {
                throw new GovernedEvidence.Rejected();
            }
            var c = chunks(p).stream().filter(chunk -> reference.chunkId().toString().equals(chunk.get("chunkId")))
                    .findFirst().orElseThrow(GovernedEvidence.Rejected::new);
            if (!reference.equals(hit(p, c, 0).provenance())) {
                throw new GovernedEvidence.Rejected();
            }
            result.add(origins.publicSnapshot(reference, PublicationRepository.map(p.get("manifest").toString()), null,
                    null));
        }
        return List.copyOf(result);
    }

    public GovernedPassage passage(KnowledgeProvenance reference) {
        var rows = active(List.of(reference.publicationId()));
        var p = rows.get(reference.publicationId());
        if (p == null) {
            return null;
        }
        for (var c : chunks(p)) {
            var h = hit(p, c, 0);
            if (reference.equals(h.provenance())) {
                return new GovernedPassage(reference.sourceId(), reference.revisionId(), reference.publicationId(),
                        reference.chunkId(), reference.locator(), reference.contentHash(), h.content(),
                        "APPROVED_KNOWLEDGE_CHUNK");
            }
        }
        return null;
    }

    public String citations(Collection<KnowledgeProvenance> references) {
        var rows = active(references.stream().map(KnowledgeProvenance::publicationId).toList());
        var text = new StringBuilder("\n\nCăn cứ đã xác minh:\n");
        for (var ref : references) {
            var p = rows.get(ref.publicationId());
            if (p == null) {
                throw new GovernedEvidence.Rejected();
            }
            var m = PublicationRepository.map(p.get("manifest").toString());
            text.append("- ").append(m.get("sourceTitle")).append(" | bản ").append(ref.revisionNumber())
                    .append(" | đoạn ").append(ref.chunkId()).append(" | ").append(ref.locator()).append(" | tầng ")
                    .append(m.get("assessedTier"));
            if (m.get("year") != null) {
                text.append(" | năm ").append(m.get("year"));
            }
            if (m.get("sourceUrl") != null) {
                text.append(" | ").append(m.get("sourceUrl"));
            }
            text.append(" | publication ").append(ref.publicationId()).append(" | source ").append(ref.sourceId())
                    .append(" | revision ").append(ref.revisionId()).append('\n');
        }
        return text.toString().stripTrailing();
    }
}
