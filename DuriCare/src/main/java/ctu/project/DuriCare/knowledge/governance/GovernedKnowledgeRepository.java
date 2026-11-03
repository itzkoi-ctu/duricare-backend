package ctu.project.DuriCare.knowledge.governance;

import ctu.project.DuriCare.agent.knowledge.*;
import ctu.project.DuriCare.device.enums.GrowthStage;
import org.springframework.stereotype.Repository;

import java.util.*;

import static ctu.project.DuriCare.knowledge.governance.PublicationCanonical.*;

/**
 * Batched authoritative PG reads. Vector text/attribution never becomes a KnowledgeHit.
 */
@Repository
public class GovernedKnowledgeRepository {
    private final PublicationRepository repo;
    private final PublicationSchema schema;
    private final PublicationConfig config;

    public GovernedKnowledgeRepository(PublicationRepository repo, PublicationSchema schema, PublicationConfig config) {
        this.repo = repo;
        this.schema = schema;
        this.config = config;
    }

    public record Candidate(UUID pointId, double score, Map<String, Object> payload) {
        public Candidate {
            payload = Collections.unmodifiableMap(new LinkedHashMap<>(payload));
        }
    }

    private String t(String name) {
        return repo.table(name);
    }

    public void lockHeads(Collection<KnowledgeProvenance> references) {
        // The source row is stable even before the head exists. UUID text gives the
        // same canonical order as PG UUID byte ordering; never Java UUID signed order.
        var ids = references.stream().map(KnowledgeProvenance::sourceId).distinct().sorted(Comparator.comparing(UUID::toString)).toList();
        for (UUID id : ids) {
            repo.jdbc().queryForList("SELECT id FROM " + t("knowledge_source") + " WHERE id=? FOR SHARE", id);
            repo.jdbc().queryForList("SELECT source_id FROM " + t("knowledge_publication_head") + " WHERE source_id=? FOR SHARE", id);
        }
    }

    private Map<UUID, Map<String, Object>> active(Collection<UUID> publications) {
        if (publications.isEmpty()) return Map.of();
        schema.requireWorkerReady();
        var ids = publications.stream().distinct().toList();
        if (ids.size() > 64) throw new GovernedEvidence.Rejected();
        String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
        var rows = repo.jdbc().queryForList("SELECT p.*,r.id run_id FROM " + t("knowledge_publication") + " p JOIN " + t("knowledge_publication_head") + " h ON h.source_id=p.source_id AND h.active_publication_id=p.id JOIN " + t("knowledge_publication_run") + " r ON r.id=p.accepted_run_id AND r.publication_id=p.id JOIN " + t("knowledge_publication_job") + " j ON j.id=r.job_id AND j.publication_id=p.id WHERE p.id IN (" + placeholders + ") AND p.status='ACTIVE' AND r.status='SUCCEEDED' AND j.kind='INDEX' AND j.status='SUCCEEDED' AND " + t("kp_snapshot_valid") + "(p.id) AND " + t("kp_receipt_valid") + "(r.id)", ids.toArray());
        var result = new HashMap<UUID, Map<String, Object>>();
        for (var p : rows)
            if (PublicationWorkerVerification.equivalent(PublicationConfig.projection(config.fingerprint()), PublicationRepository.map(p.get("fingerprint").toString())))
                result.put((UUID) p.get("id"), p);
        return result;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> chunks(Map<String, Object> p) {
        var raw = (List<Map<String, Object>>) PublicationRepository.map(p.get("manifest").toString()).get("chunks");
        // JSONB key iteration order is not DURI-PUB-C14N-1 order.
        return raw.stream().map(c -> (Map<String, Object>) object("chunkId", c.get("chunkId"), "position", c.get("position"), "chunkTitle", c.get("chunkTitle"), "topic", c.get("topic"), "stage", c.get("stage"), "content", c.get("content"), "locator", c.get("locator"))).toList();
    }

    private KnowledgeHit hit(Map<String, Object> p, Map<String, Object> c, double score) {
        var m = PublicationRepository.map(p.get("manifest").toString());
        var ref = new KnowledgeProvenance("GOVERNED", (UUID) p.get("id"), (UUID) p.get("run_id"), (UUID) p.get("source_id"), (UUID) p.get("revision_id"), ((Number) p.get("revision_number")).intValue(), UUID.fromString(c.get("chunkId").toString()), (String) c.get("locator"), p.get("manifest_hash").toString(), hash((String) c.get("content")), (String) m.get("tierPolicyVersion"));
        String url = (String) m.get("sourceUrl");
        if (url != null && !url.matches("(?i)^https?://.+")) throw new GovernedEvidence.Rejected();
        return new KnowledgeHit(ref.hitId(), (String) c.get("content"), (String) m.get("sourceTitle"), KnowledgeEntry.Tier.valueOf((String) m.get("assessedTier")), url, score, 0, 0, ref);
    }

    public List<KnowledgeHit> validate(List<Candidate> candidates, GrowthStage stage, KnowledgeEntry.Topic topic) {
        var ids = new HashSet<UUID>();
        for (var q : candidates)
            try {
                ids.add(UUID.fromString(q.payload().get("publicationId").toString()));
            } catch (RuntimeException ignored) {
            }
        var active = active(ids);
        var result = new ArrayList<KnowledgeHit>();
        for (var q : candidates)
            try {
                if (!Double.isFinite(q.score())) continue;
                var p = active.get(UUID.fromString(q.payload().get("publicationId").toString()));
                if (p == null) continue;
                for (var c : chunks(p))
                    if (c.get("chunkId").equals(q.payload().get("chunkId"))) {
                        if (stage != null && c.get("stage") != null && !stage.name().equals(c.get("stage"))) continue;
                        if (topic != null && !topic.name().equals(c.get("topic"))) continue;
                        var h = hit(p, c, q.score());
                        var m = PublicationRepository.map(p.get("manifest").toString());
                        var expected = PublicationWorkerVerification.payload((UUID) p.get("id"), (UUID) p.get("run_id"), ((Number) p.get("generation")).longValue(), m, c, p.get("manifest_hash").toString(), p.get("fingerprint_hash").toString());
                        if (PublicationWorkerVerification.pointId((UUID) p.get("id"), (UUID) p.get("run_id"), h.provenance().chunkId()).equals(q.pointId()) && PublicationWorkerVerification.equivalent(expected, q.payload()))
                            result.add(h);
                    }
            } catch (IllegalArgumentException |
                     NullPointerException ignored) { /* malformed untrusted vector candidate */ }
        return result;
    }

    public Set<KnowledgeProvenance> validReferences(Collection<KnowledgeProvenance> references) {
        var rows = active(references.stream().map(KnowledgeProvenance::publicationId).toList());
        var valid = new HashSet<KnowledgeProvenance>();
        for (var ref : references) {
            var p = rows.get(ref.publicationId());
            if (p == null) continue;
            for (var c : chunks(p))
                if (c.get("chunkId").equals(ref.chunkId().toString()) && hit(p, c, 0).provenance().equals(ref))
                    valid.add(ref);
        }
        return Set.copyOf(valid);
    }

    public boolean eligible(Collection<KnowledgeProvenance> references) {
        return validReferences(references).containsAll(references);
    }

    public String citations(Collection<KnowledgeProvenance> references) {
        var rows = active(references.stream().map(KnowledgeProvenance::publicationId).toList());
        var text = new StringBuilder("\n\nCăn cứ đã xác minh:\n");
        for (var ref : references) {
            var p = rows.get(ref.publicationId());
            if (p == null) throw new GovernedEvidence.Rejected();
            var m = PublicationRepository.map(p.get("manifest").toString());
            text.append("- ").append(m.get("sourceTitle")).append(" | bản ").append(ref.revisionNumber())
                    .append(" | đoạn ").append(ref.chunkId()).append(" | ").append(ref.locator())
                    .append(" | tầng ").append(m.get("assessedTier"));
            if (m.get("year") != null) text.append(" | năm ").append(m.get("year"));
            if (m.get("sourceUrl") != null) text.append(" | ").append(m.get("sourceUrl"));
            text.append(" | publication ").append(ref.publicationId()).append(" | source ").append(ref.sourceId())
                    .append(" | revision ").append(ref.revisionId()).append('\n');
        }
        return text.toString().stripTrailing();
    }
}
