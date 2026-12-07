package ctu.project.duricare.care.planning.ai.dto;

import java.time.Instant;

import tools.jackson.databind.JsonNode;

public record CareAiView(String schemaVersion, String proposalId, String farmId, String zoneId, String state,
        String version, Instant createdAt, Instant capturedAt, Instant expiresAt, int pollAfterSeconds,
        String contextHash, String resultHash, String safeErrorCode, String adoptionOperationId, JsonNode result) {
}
