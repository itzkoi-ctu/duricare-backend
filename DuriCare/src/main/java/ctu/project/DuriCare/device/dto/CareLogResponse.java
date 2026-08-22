package ctu.project.DuriCare.device.dto;

import java.time.Instant;

public record CareLogResponse(
        Long id,
        Long zoneId,
        String zoneCode,
        Long treeId,
        String actionType,
        String note,
        String performBy,
        Instant performedAt) {
}
