package ctu.project.DuriCare.device.dto;

import java.time.Instant;

import ctu.project.DuriCare.device.enums.MetricStatus;

public record MetricResponse(
        Double value,
        String unit,
        Instant recordedAt,
        MetricStatus status,
        Double targetMin,
        Double targetMax,
        String source) {
    public MetricResponse(Double value, String unit, Instant recordedAt, MetricStatus status, Double targetMin, Double targetMax) {
        this(value, unit, recordedAt, status, targetMin, targetMax, null);
    }
}
