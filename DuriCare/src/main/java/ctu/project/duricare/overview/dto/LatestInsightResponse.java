package ctu.project.duricare.overview.dto;

import java.time.Instant;

public record LatestInsightResponse(String zoneCode, String message, Instant createdAt) {
}
