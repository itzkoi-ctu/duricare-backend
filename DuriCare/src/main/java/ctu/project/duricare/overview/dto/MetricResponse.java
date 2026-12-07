package ctu.project.duricare.overview.dto;

import java.time.Instant;

import ctu.project.duricare.telemetry.dto.MetricStatus;
import ctu.project.duricare.telemetry.source.dto.PublicReadingLineage;

public record MetricResponse(Double value, String unit, Instant recordedAt, MetricStatus status, Double targetMin,
        Double targetMax, String source, String dataBasis, Long sourceStreamId, Long sourceAssignmentId,
        String publicProviderLabel, String publicStreamLabel, String timeBasis, String identityAssurance) {
    public MetricResponse(Double value, String unit, Instant recordedAt, MetricStatus status, Double targetMin,
            Double targetMax, String source, String dataBasis) {
        this(value, unit, recordedAt, status, targetMin, targetMax, source, dataBasis, null, null, null, null, null,
                null);
    }

    public MetricResponse(Double value, String unit, Instant recordedAt, MetricStatus status, Double targetMin,
            Double targetMax, String source) {
        this(value, unit, recordedAt, status, targetMin, targetMax, source, "UNSPECIFIED");
    }

    public MetricResponse(Double value, String unit, Instant recordedAt, MetricStatus status, Double targetMin,
            Double targetMax) {
        this(value, unit, recordedAt, status, targetMin, targetMax, null);
    }

    public MetricResponse withLineage(Long streamId, Long assignmentId, String basis, String assurance,
            PublicReadingLineage labels) {
        return new MetricResponse(value, unit, recordedAt, status, targetMin, targetMax, source, dataBasis, streamId,
                assignmentId, labels == null ? null : labels.publicProviderLabel(),
                labels == null ? null : labels.publicStreamLabel(), basis, assurance);
    }
}
