package ctu.project.duricare.overview.dto;

import java.time.Instant;

import ctu.project.duricare.telemetry.dto.MetricStatus;

public record MetricResponse(Double value, String unit, Instant recordedAt, MetricStatus status, Double targetMin,
        Double targetMax, String source) {
    public MetricResponse(Double value, String unit, Instant recordedAt, MetricStatus status, Double targetMin,
            Double targetMax) {
        this(value, unit, recordedAt, status, targetMin, targetMax, null);
    }
}
