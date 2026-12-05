package ctu.project.duricare.telemetry.dto;

import java.time.Instant;

/**
 * Raw chemistry readings: plausibility is not an agronomic interpretation.
 */
public record SoilMetricResponse(Double value, String unit, Instant recordedAt, MetricStatus status, String source) {
}
