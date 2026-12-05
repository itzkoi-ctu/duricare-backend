package ctu.project.duricare.telemetry.source.dto;

import java.time.Instant;

import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;

public record SourceReadingEvidence(Long readingId, Long sensorId, String zoneCode, Double value, Instant recordAt,
        String source, Long streamId, Long assignmentId, String timeBasis, String identityAssurance, String dataBasis) {
    public SourceReadingEvidence(Long readingId, Long sensorId, String zoneCode, Double value, Instant recordAt,
            String source, Long streamId, Long assignmentId, String timeBasis, String identityAssurance) {
        this(readingId, sensorId, zoneCode, value, recordAt, source, streamId, assignmentId, timeBasis,
                identityAssurance, "UNSPECIFIED");
    }

    public static SourceReadingEvidence of(SensorReading r) {
        return of(r, r.getSensor());
    }

    public static SourceReadingEvidence of(SensorReading r, Sensor sensor) {
        return new SourceReadingEvidence(r.getId(), sensor == null ? null : sensor.getId(),
                sensor == null || sensor.getZone() == null ? null : sensor.getZone().getCode(), r.getValue(),
                r.getRecordAt(), r.getSource(), r.getSourceStreamId(), r.getSourceAssignmentId(), r.getTimeBasis(),
                r.getIdentityAssurance(), r.getDataBasis());
    }
}
