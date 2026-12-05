package ctu.project.duricare.knowledge.retrieval.dto;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Provider-neutral retrieval candidate; validation still occurs in PostgreSQL. */
public record GovernedKnowledgeCandidate(UUID pointId, double score, Map<String, Object> payload) {
    public GovernedKnowledgeCandidate {
        payload = Collections.unmodifiableMap(new LinkedHashMap<>(payload));
    }
}
