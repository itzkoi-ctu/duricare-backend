package ctu.project.duricare.telemetry.dto;

import java.time.Instant;

/** Raw chemistry: acquisition basis and plausibility do not establish agronomic correctness. */
public record SoilMetricResponse(Double value, String unit, Instant recordedAt, MetricStatus status, String source,
        String dataBasis) {
    public SoilMetricResponse(Double value, String unit, Instant recordedAt, MetricStatus status, String source) {
        this(value, unit, recordedAt, status, source, "UNSPECIFIED");
    }
}
