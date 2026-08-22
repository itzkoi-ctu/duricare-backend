package ctu.project.DuriCare.device.dto;

import java.time.Instant;

public record CareLogRequest(
        Long zoneId,
        Long treeId,
        String actionType,
        String note,
        String performBy,
        Instant performedAt) {
}
