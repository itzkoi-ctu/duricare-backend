package ctu.project.duricare.telemetry.dto;

import java.time.Instant;

import ctu.project.duricare.telemetry.source.dto.PublicReadingLineage;

/** Raw chemistry: acquisition basis and plausibility do not establish agronomic correctness. */
public record SoilMetricResponse(Double value, String unit, Instant recordedAt, MetricStatus status, String source,
        String dataBasis, Long sourceStreamId, Long sourceAssignmentId, String publicProviderLabel,
        String publicStreamLabel, String timeBasis, String identityAssurance) {
    public SoilMetricResponse(Double value, String unit, Instant recordedAt, MetricStatus status, String source,
            String dataBasis) {
        this(value, unit, recordedAt, status, source, dataBasis, null, null, null, null, null, null);
    }

    public SoilMetricResponse(Double value, String unit, Instant recordedAt, MetricStatus status, String source) {
        this(value, unit, recordedAt, status, source, "UNSPECIFIED");
    }

    public SoilMetricResponse withLineage(Long streamId, Long assignmentId, String basis, String assurance,
            PublicReadingLineage labels) {
        return new SoilMetricResponse(value, unit, recordedAt, status, source, dataBasis, streamId, assignmentId,
                labels == null ? null : labels.publicProviderLabel(),
                labels == null ? null : labels.publicStreamLabel(), basis, assurance);
    }
}
