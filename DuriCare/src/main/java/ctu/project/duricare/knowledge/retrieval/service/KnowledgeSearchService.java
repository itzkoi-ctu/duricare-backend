package ctu.project.duricare.knowledge.retrieval.service;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.knowledge.retrieval.client.QdrantKnowledgeCandidates;
import ctu.project.duricare.knowledge.retrieval.config.KnowledgeProperties;
import ctu.project.duricare.knowledge.retrieval.config.KnowledgeProperties.Mode;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry.Tier;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry.Topic;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeHit;

@Service
public class KnowledgeSearchService {
    private final QdrantKnowledgeCandidates candidates;
    private final KnowledgeProperties properties;
    private final ObjectProvider<GovernedRetrievalService> integration;

    public KnowledgeSearchService(QdrantKnowledgeCandidates candidates, KnowledgeProperties properties) {
        this(candidates, properties, null);
    }

    @Autowired
    public KnowledgeSearchService(QdrantKnowledgeCandidates candidates, KnowledgeProperties properties,
            ObjectProvider<GovernedRetrievalService> integration) {
        this.candidates = candidates;
        this.properties = properties;
        this.integration = integration;
    }

    public boolean governedEnabled() {
        return integration != null && integration.getObject().enabled();
    }

    public List<KnowledgeHit> search(String query, GrowthStage stage, Topic topic) {
        if (governedEnabled()) {
            return integration.getObject().search(query, stage, topic, null);
        }
        return rank(fetch(query, stage, topic), properties.getRank().getMode());
    }

    public List<KnowledgeHit> search(String query, GrowthStage stage, Topic topic, GovernedEvidence evidence) {
        return governedEnabled()
                ? integration.getObject().search(query, stage, topic, evidence)
                : search(query, stage, topic);
    }

    public record Comparison(List<KnowledgeHit> similarityOnly, List<KnowledgeHit> weighted) {
    }

    public Comparison compare(String query, GrowthStage stage, Topic topic) {
        if (governedEnabled()) {
            var service = integration.getObject();
            var pool = service.pool(query, stage, topic);
            return new Comparison(service.rank(pool, Mode.SIMILARITY_ONLY), service.rank(pool, Mode.WEIGHTED));
        }
        var documents = fetch(query, stage, topic); // One embedding/search, identical candidate pool for both modes.
        return new Comparison(rank(documents, Mode.SIMILARITY_ONLY), rank(documents, Mode.WEIGHTED));
    }

    private List<Document> fetch(String query, GrowthStage stage, Topic topic) {
        properties.validate();
        if (query == null || query.isBlank()) {
            return List.of();
        }
        return candidates.fetch(query, stage, topic, properties.getRank().getCandidates());
    }

    public List<KnowledgeHit> rank(List<Document> documents, Mode mode) {
        properties.validate();
        if (documents == null) {
            return List.of();
        }
        return documents.stream().filter(Objects::nonNull).filter(d -> d.getText() != null && !d.getText().isBlank())
                .map(d -> {
                    var metadata = d.getMetadata();
                    Tier tier;
                    try {
                        tier = Tier.valueOf(Objects.toString(metadata.get("tier"), "UNKNOWN"));
                    } catch (IllegalArgumentException exception) {
                        tier = Tier.UNKNOWN;
                    }
                    String source = (String) metadata.get("sourceName");
                    if (source == null || source.isBlank()) {
                        tier = Tier.UNKNOWN;
                        source = null;
                    }
                    double raw = d.getScore() == null ? 0 : d.getScore();
                    double similarity = Double.isFinite(raw) ? Math.max(0, Math.min(1, raw)) : 0;
                    double weight = properties.getRank().getTierWeights().get(tier);
                    double score = mode == Mode.SIMILARITY_ONLY
                            ? similarity
                            : properties.getRank().getSimilarityWeight() * similarity
                                    + properties.getRank().getTierWeight() * weight;
                    return new KnowledgeHit(Objects.toString(metadata.get("id"), d.getId()), d.getText(), source, tier,
                            (String) metadata.get("sourceUrl"), similarity, weight, score);
                }).filter(h -> properties.getMinFinalScore() == 0 || h.finalScore() >= properties.getMinFinalScore())
                .sorted(Comparator.comparingDouble(KnowledgeHit::finalScore).reversed().thenComparing(KnowledgeHit::id))
                .limit(properties.getRank().getReturn()).toList();
    }
}
