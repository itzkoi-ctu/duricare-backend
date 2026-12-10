package ctu.project.duricare.care.planning.dto;

import java.util.UUID;

import tools.jackson.databind.JsonNode;

/** Planning-neutral candidate anchors supplied by the already authorized proposal/draft reader. */
public record CareBudgetCandidate(
        CareBudgetPreview.Candidate binding, JsonNode draft, UUID profileRevisionId, String profileHash,
        UUID cycleId, Long expectedCycleVersion, long historyEpoch, UUID ruleRevisionId, String ruleArtifactHash) {
}
