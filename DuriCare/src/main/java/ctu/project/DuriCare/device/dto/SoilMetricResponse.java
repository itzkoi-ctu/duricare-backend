package ctu.project.DuriCare.device.dto;

import java.time.Instant;

import ctu.project.DuriCare.device.enums.MetricStatus;

/**
 * Raw chemistry readings: plausibility is not an agronomic interpretation.
 */
public record SoilMetricResponse(Double value, String unit, Instant recordedAt, MetricStatus status, String source) {
}
