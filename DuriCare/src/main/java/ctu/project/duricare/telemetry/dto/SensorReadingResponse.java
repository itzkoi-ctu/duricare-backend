package ctu.project.duricare.telemetry.dto;

import java.time.Instant;

public record SensorReadingResponse(Long id, Long sensorId, Double value, Instant recordAt, String source,
        String dataBasis, String sourceStreamId, String sourceAssignmentId, String observedUnit, String timeBasis,
        String identityAssurance) {
    public SensorReadingResponse(Long id, Long sensorId, Double value, Instant recordAt, String source) {
        this(id, sensorId, value, recordAt, source, "UNSPECIFIED", null, null, null, null, null);
    }

    public SensorReadingResponse(Long id, Long sensorId, Double value, Instant recordAt) {
        this(id, sensorId, value, recordAt, null);
    }
}
