package ctu.project.DuriCare.device.dto;

import java.time.Instant;

import ctu.project.DuriCare.device.enums.MetricStatus;

public record MetricResponse(
        Double value,
        String unit,
        Instant recordedAt,
        MetricStatus status,
        Double targetMin,
        Double targetMax) {
}
