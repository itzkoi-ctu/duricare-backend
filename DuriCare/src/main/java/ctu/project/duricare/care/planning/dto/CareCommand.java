package ctu.project.duricare.care.planning.dto;

import java.util.UUID;

import tools.jackson.databind.JsonNode;

public record CareCommand(UUID operationId, long farmId, long zoneId, String kind, JsonNode payload, String canonical,
        String requestHash) {
}
