package ctu.project.duricare.knowledge.retrieval.service;

import java.util.ArrayList;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.care.planning.service.CareRuleEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeProvenance;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedKnowledgeRepository;

@Component
public final class CareRuleEvidenceAdapter implements CareRuleEvidence {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final ObjectProvider<GovernedKnowledgeRepository> repository;

    public CareRuleEvidenceAdapter(ObjectProvider<GovernedKnowledgeRepository> repository) {
        this.repository = repository;
    }

    @Override
    public boolean eligible(JsonNode references) {
        if (references == null || !references.isArray() || references.isEmpty() || references.size() > 20) {
            return false;
        }
        var existing = repository.getIfAvailable();
        if (existing == null) {
            return false;
        }
        try {
            var parsed = new ArrayList<KnowledgeProvenance>();
            for (JsonNode reference : references) {
                parsed.add(JSON.treeToValue(reference, KnowledgeProvenance.class));
            }
            return existing.eligible(parsed);
        } catch (RuntimeException invalidOrUnavailable) {
            return false;
        }
    }
}
