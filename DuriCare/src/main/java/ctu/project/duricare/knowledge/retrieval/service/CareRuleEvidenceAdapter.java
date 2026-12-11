package ctu.project.duricare.knowledge.retrieval.service;

import java.util.ArrayList;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.TransactionException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.care.planning.service.CareRuleEvidence;
import ctu.project.duricare.knowledge.publication.exception.PublicationException;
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
        return eligible(references, false);
    }

    @Override
    public boolean eligibleRead(JsonNode references) {
        return eligible(references, true);
    }

    private boolean eligible(JsonNode references, boolean read) {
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
        } catch (DataAccessException | TransactionException unavailable) {
            if (read) {
                throw unavailable;
            }
            return false;
        } catch (PublicationException unavailable) {
            if (read) {
                throw new DataAccessResourceFailureException("Governed eligibility unavailable", unavailable);
            }
            return false;
        } catch (RuntimeException invalidOrUnavailable) {
            return false;
        }
    }
}
