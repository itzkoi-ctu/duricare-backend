package ctu.project.duricare.care.planning.ai.dto;

import java.time.Instant;

import tools.jackson.databind.JsonNode;

import ctu.project.duricare.care.planning.dto.CareBudgetPreview;

public record CareAiView(String schemaVersion, String proposalId, String farmId, String zoneId, String state,
        String version, Instant createdAt, Instant capturedAt, Instant expiresAt, int pollAfterSeconds,
        String contextHash, String resultHash, String safeErrorCode, String adoptionOperationId, JsonNode result,
        CareBudgetPreview prospectiveBudget) {
    public CareAiView(String schemaVersion, String proposalId, String farmId, String zoneId, String state,
            String version, Instant createdAt, Instant capturedAt, Instant expiresAt, int pollAfterSeconds,
            String contextHash, String resultHash, String safeErrorCode, String adoptionOperationId, JsonNode result) {
        this(schemaVersion, proposalId, farmId, zoneId, state, version, createdAt, capturedAt, expiresAt,
                pollAfterSeconds, contextHash, resultHash, safeErrorCode, adoptionOperationId, result, null);
    }

    public CareAiView withProspectiveBudget(CareBudgetPreview preview) {
        return new CareAiView(schemaVersion, proposalId, farmId, zoneId, state, version, createdAt, capturedAt,
                expiresAt, pollAfterSeconds, contextHash, resultHash, safeErrorCode, adoptionOperationId, result, preview);
    }
}
