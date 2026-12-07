package ctu.project.duricare.knowledge.retrieval.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;

import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.knowledge.retrieval.config.GovernedRetrievalRuntime;
import ctu.project.duricare.knowledge.retrieval.config.KnowledgeProperties;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedKnowledgeCandidate;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeHit;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedKnowledgeRepository;
import ctu.project.duricare.knowledge.retrieval.service.EvidenceDiagnostics.RetrievalPhase;

import static ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry.Tier;
import static ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry.Topic;

/**
 * Bounded native retrieval; no cross-request eligibility/embedding cache.
 */
@Service
@Slf4j
public class GovernedRetrievalService {
    private final GovernedRetrievalRuntime runtime;
    private final GovernedKnowledgeRepository rows;
    private final GovernedGateService gates;
    private final KnowledgeProperties properties;

    public GovernedRetrievalService(GovernedRetrievalRuntime runtime, GovernedKnowledgeRepository rows,
            GovernedGateService gates, KnowledgeProperties properties) {
        this.runtime = runtime;
        this.rows = rows;
        this.gates = gates;
        this.properties = properties;
    }

    public boolean enabled() {
        return runtime.enabled();
    }

    public record Pool(List<KnowledgeHit> hits, GovernedEvidence.Diagnostic diagnostic) {
    }

    static String tie(KnowledgeHit h) {
        return h.provenance() == null ? "L:" + h.id() : h.id();
    }

    private static Comparator<KnowledgeHit> rawOrder() {
        return Comparator.comparingDouble(KnowledgeHit::similarity).reversed()
                .thenComparing(GovernedRetrievalService::tie);
    }

    private List<KnowledgeHit> legacy(List<Document> documents) {
        var dedup = new LinkedHashMap<String, KnowledgeHit>();
        for (var d : documents) {
            if (d != null && d.getText() != null && !d.getText().isBlank()) {
                var m = d.getMetadata();
                Tier tier;
                try {
                    tier = Tier.valueOf(Objects.toString(m.get("tier"), "UNKNOWN"));
                } catch (IllegalArgumentException e) {
                    tier = Tier.UNKNOWN;
                }
                String source = (String) m.get("sourceName");
                if (source == null || source.isBlank()) {
                    tier = Tier.UNKNOWN;
                    source = null;
                }
                double raw = d.getScore() == null ? 0 : d.getScore();
                if (!Double.isFinite(raw)) {
                    raw = 0;
                }
                var h = new KnowledgeHit(Objects.toString(m.get("id"), d.getId()), d.getText(), source, tier,
                        (String) m.get("sourceUrl"), raw, 0, 0);
                dedup.merge(h.id(), h, (a, b) -> a.similarity() >= b.similarity() ? a : b);
            }
        }
        return List.copyOf(dedup.values());
    }

    private List<KnowledgeHit> merge(List<KnowledgeHit> legacy, Collection<KnowledgeHit> governed, int c) {
        var union = new ArrayList<>(legacy);
        union.addAll(governed.stream().sorted(rawOrder()).limit(c).toList());
        return union.stream().sorted(rawOrder()).limit(c).toList();
    }

    public Pool pool(String query, GrowthStage stage, Topic topic) {
        return pool(query, stage, topic, null);
    }

    private Pool pool(String query, GrowthStage stage, Topic topic, GovernedEvidence evidence) {
        var port = runtime.requireReady();
        int c = properties.getRank().getCandidates();
        String scope = "stage=" + (stage == null ? "ANY" : stage.name()) + ",topic="
                + (topic == null ? "ANY" : topic.name());
        if (query == null || query.isBlank()) {
            return new Pool(List.of(), new GovernedEvidence.Diagnostic("EXHAUSTED", 0, 0, scope));
        }
        float[] vector = port.embed(query);
        if (vector == null || vector.length != port.fingerprint().dimension()) {
            throw new IllegalStateException("GOVERNED_QUERY_VECTOR_INVALID");
        }
        for (float f : vector) {
            if (!Float.isFinite(f)) {
                throw new IllegalStateException("GOVERNED_QUERY_VECTOR_INVALID");
            }
        }
        // A legacy failure propagates before any governed call; never use governed to bypass it.
        var legacy = legacy(port.legacy(vector, stage, topic, c));
        var seen = new LinkedHashMap<UUID, GovernedKnowledgeCandidate>();
        var inspected = new HashSet<String>();
        List<KnowledgeHit> selected = merge(legacy, List.of(), c);
        String state = "BUDGET_EXHAUSTED";
        int validCount = 0;
        for (int round = 0; round < 4; round++) {
            int limit = c << round;
            RetrievalPhase phase = RetrievalPhase.GOVERNED_SEARCH;
            long phaseStarted = System.nanoTime();
            try {
                var page = port.governedPage(vector, stage, topic, limit);
                if (page == null || page.points().size() > limit) {
                    throw new IllegalStateException("Invalid governed search response");
                }
                int position = 0;
                for (var point : page.points()) {
                    // Missing IDs cannot establish distinctness: conservatively charge each
                    // such occurrence to the existing budget, never admit an invented ID.
                    String key = point.rawIdentity() == null
                            ? "missing:" + round + ":" + position
                            : point.rawIdentity();
                    position++;
                    if (!inspected.contains(key) && inspected.size() >= 64) {
                        continue;
                    }
                    inspected.add(key);
                    var p = point.candidate();
                    if (p != null && p.pointId() != null && ("uuid:" + p.pointId()).equals(point.rawIdentity())) {
                        seen.put(p.pointId(), p);
                    }
                }
                phase = RetrievalPhase.CANDIDATE_VALIDATION;
                phaseStarted = System.nanoTime();
                var valid = new LinkedHashMap<String, KnowledgeHit>();
                for (var h : rows.validate(List.copyOf(seen.values()), stage, topic)) {
                    valid.merge(h.id(), h, (a, b) -> a.similarity() >= b.similarity() ? a : b);
                }
                // A rechecks the actually selected candidate pool; stale before A loses.
                for (int attempt = 0, max = valid.size(); attempt <= max; attempt++) {
                    selected = merge(legacy, valid.values(), c);
                    phase = RetrievalPhase.SELECTION_ADMISSION;
                    phaseStarted = System.nanoTime();
                    var accepted = gates.acceptSelected(selected);
                    if (accepted.size() == selected.size()) {
                        break;
                    }
                    var kept = new HashSet<>(accepted.stream().map(KnowledgeHit::id).toList());
                    for (var h : selected) {
                        if (h.provenance() != null && !kept.contains(h.id())) {
                            valid.remove(h.id());
                        }
                    }
                    selected = accepted;
                }
                validCount = valid.size();
                if (validCount >= c) {
                    state = "COMPLETE";
                    break;
                }
                if (page.points().size() < limit) {
                    state = "EXHAUSTED";
                    break;
                }
                if (inspected.size() >= 64) {
                    break;
                }
            } catch (RuntimeException unavailable) {
                EvidenceDiagnostics.retrievalUnavailable(evidence, phase, unavailable, round + 1,
                        inspected.size(), (System.nanoTime() - phaseStarted) / 1_000_000);
                state = "UNAVAILABLE";
                selected = merge(legacy, List.of(), c);
                validCount = 0;
                break;
            }
        }
        var diagnostic = new GovernedEvidence.Diagnostic(state, inspected.size(),
                Math.max(0, inspected.size() - validCount), scope);
        log.info("Governed retrieval status={} distinctPoints={} rejected={} scope={}", diagnostic.status(),
                diagnostic.distinctPoints(), diagnostic.rejected(), diagnostic.scope());
        return new Pool(List.copyOf(selected), diagnostic);
    }

    public List<KnowledgeHit> rank(Pool pool, KnowledgeProperties.Mode mode) {
        return pool.hits().stream().map(h -> {
            double similarity = Double.isFinite(h.similarity()) ? Math.max(0, Math.min(1, h.similarity())) : 0;
            double weight = properties.getRank().getTierWeights().get(h.tier());
            double finalScore = mode == KnowledgeProperties.Mode.SIMILARITY_ONLY
                    ? similarity
                    : properties.getRank().getSimilarityWeight() * similarity
                            + properties.getRank().getTierWeight() * weight;
            return new KnowledgeHit(h.id(), h.content(), h.sourceName(), h.tier(), h.sourceUrl(), similarity, weight,
                    finalScore, h.provenance(), h.citationSnapshot());
        }).filter(h -> properties.getMinFinalScore() == 0 || h.finalScore() >= properties.getMinFinalScore())
                .sorted(Comparator.comparingDouble(KnowledgeHit::finalScore).reversed()
                        .thenComparing(GovernedRetrievalService::tie))
                .limit(properties.getRank().getReturn()).toList();
    }

    public List<KnowledgeHit> search(String query, GrowthStage stage, Topic topic, GovernedEvidence evidence) {
        var pool = pool(query, stage, topic, evidence);
        var hits = rank(pool, properties.getRank().getMode());
        if (evidence != null) {
            evidence.diagnostic(pool.diagnostic());
            evidence.accept(hits);
        }
        return hits;
    }
}
