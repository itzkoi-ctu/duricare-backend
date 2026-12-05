package ctu.project.duricare.care.dto;

import java.time.Instant;

public record CareLogRequest(Long zoneId, Long treeId, String actionType, String note, String performBy,
        Instant performedAt) {
}
