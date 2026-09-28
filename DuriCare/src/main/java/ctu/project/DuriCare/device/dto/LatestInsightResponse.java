package ctu.project.DuriCare.device.dto;

import java.time.Instant;

public record LatestInsightResponse(
        String zoneCode,
        String message,
        Instant createdAt) {
}
