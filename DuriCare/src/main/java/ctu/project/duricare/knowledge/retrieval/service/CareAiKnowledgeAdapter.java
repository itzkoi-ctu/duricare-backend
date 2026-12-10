package ctu.project.duricare.knowledge.retrieval.service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.function.Supplier;

import org.springframework.stereotype.Component;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;

import ctu.project.duricare.care.planning.ai.service.CareAiFailure;
import ctu.project.duricare.care.planning.ai.service.CareAiKnowledgePort;
import ctu.project.duricare.care.planning.service.CareCommandCodec;
import ctu.project.duricare.care.planning.service.CarePlanDocuments;
import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry.Tier;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry.Topic;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeProvenance;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.publication.exception.PublicationException;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedKnowledgeRepository;

/** Same retrieval/index/gates as chat; no additional tool registry, collection or provider configuration. */
@Component
public final class CareAiKnowledgeAdapter implements CareAiKnowledgePort {
    private final KnowledgeSearchService search;
    private final GovernedKnowledgeRepository repository;

    public CareAiKnowledgeAdapter(KnowledgeSearchService search, GovernedKnowledgeRepository repository) {
        this.search = search;
        this.repository = repository;
    }

    @Override
    public JsonNode retrieve(String stage, JsonNode requiredReferences) {
        if (!search.governedEnabled() || TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new CareAiFailure(422, "CCPA_EVIDENCE_UNAVAILABLE");
        }
        var hits = search.search("Hướng dẫn bón phân và lịch chăm sóc cây sầu riêng theo giai đoạn",
                GrowthStage.valueOf(stage), null);
        if (hits.isEmpty() || hits.stream().anyMatch(h -> h.provenance() == null || h.tier() == Tier.UNKNOWN
                || h.sourceName() == null || h.sourceName().isBlank())) {
            throw new CareAiFailure(422, "CCPA_EVIDENCE_UNAVAILABLE");
        }
        var result = CareCommandCodec.JSON.createArrayNode();
        var seen = new HashSet<KnowledgeProvenance>();
        for (var hit : hits) {
            if (seen.add(hit.provenance())) {
                add(result, hit.provenance(), hit.content(), "RANKED_RETRIEVAL");
            }
        }
        for (var node : requiredReferences) {
            var ref = CareCommandCodec.JSON.treeToValue(node, KnowledgeProvenance.class);
            if (seen.add(ref)) {
                if (!repository.eligible(List.of(ref))) {
                    throw new CareAiFailure(422, "CCPA_EVIDENCE_UNAVAILABLE");
                }
                add(result, ref, repository.passage(ref).content(), "REQUIRED_BY_ENVELOPE");
            }
        }
        return result;
    }

    private void add(ArrayNode target, KnowledgeProvenance ref, String content, String selection) {
        if (target.size() >= 8 || content == null || content.codePointCount(0, content.length()) > 2000) {
            throw new CareAiFailure(422, "CCPA_EVIDENCE_UNAVAILABLE");
        }
        var entry = CarePlanDocuments.object().put("handle", "source-" + (target.size() + 1)).put("content", content)
                .put("selection", selection);
        entry.set("reference", CareCommandCodec.JSON.valueToTree(ref));
        target.add(entry);
    }

    @Override
    public <T> T admit(JsonNode references, Supplier<T> persistence) {
        if (!search.governedEnabled() || !TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new CareAiFailure(503, "CCPA_EVIDENCE_UNAVAILABLE");
        }
        var parsed = new ArrayList<KnowledgeProvenance>();
        for (var node : references) {
            parsed.add(CareCommandCodec.JSON.treeToValue(node.get("reference"), KnowledgeProvenance.class));
        }
        if (parsed.isEmpty() || parsed.size() > 8) {
            throw new CareAiFailure(422, "CCPA_EVIDENCE_UNAVAILABLE");
        }
        repository.lockHeads(parsed);
        if (!repository.eligible(parsed)) {
            throw new CareAiFailure(422, "CCPA_EVIDENCE_UNAVAILABLE");
        }
        // The exact referenced content hash is part of each current eligible provenance.
        return persistence.get();
    }

    @Override
    public boolean eligible(JsonNode references) {
        if (!search.governedEnabled() || !TransactionSynchronizationManager.isActualTransactionActive()
                || references == null || !references.isArray() || references.isEmpty() || references.size() > 8) {
            return false;
        }
        try {
            var parsed = new ArrayList<KnowledgeProvenance>();
            for (var node : references) {
                parsed.add(CareCommandCodec.JSON.treeToValue(node.get("reference"), KnowledgeProvenance.class));
            }
            return repository.eligible(parsed);
        } catch (PublicationException unavailable) {
            throw new DataAccessResourceFailureException("Governed eligibility unavailable", unavailable);
        } catch (JacksonException | IllegalArgumentException | NullPointerException | GovernedEvidence.Rejected rejected) {
            return false;
        }
    }
}
