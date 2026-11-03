package ctu.project.DuriCare.device.source;

import ctu.project.DuriCare.device.entity.SensorReading;

import java.time.Instant;

public record SourceReadingEvidence(Long readingId, Long sensorId, String zoneCode, Double value, Instant recordAt,
                                    String source, Long streamId, Long assignmentId, String timeBasis,
                                    String identityAssurance) {
    public static SourceReadingEvidence of(SensorReading r) {
        return of(r, r.getSensor());
    }

    public static SourceReadingEvidence of(SensorReading r, ctu.project.DuriCare.device.entity.Sensor sensor) {
        return new SourceReadingEvidence(r.getId(), sensor == null ? null : sensor.getId(),
                sensor == null || sensor.getZone() == null ? null : sensor.getZone().getCode(), r.getValue(), r.getRecordAt(), r.getSource(), r.getSourceStreamId(), r.getSourceAssignmentId(), r.getTimeBasis(), r.getIdentityAssurance());
    }
}
