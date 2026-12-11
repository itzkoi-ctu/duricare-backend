package ctu.project.duricare.care.planning.service;

import tools.jackson.databind.JsonNode;

/** Read-only existing knowledge eligibility; no embedding, model call or new indexing pipeline. */
public interface CareRuleEvidence {
    boolean eligible(JsonNode references);

    /** Read projections must propagate store/transaction failures to their outer safe 503 boundary. */
    default boolean eligibleRead(JsonNode references) {
        return eligible(references);
    }
}
