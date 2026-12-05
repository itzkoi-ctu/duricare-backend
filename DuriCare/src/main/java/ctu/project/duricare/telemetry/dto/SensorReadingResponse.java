package ctu.project.duricare.telemetry.dto;

import java.time.Instant;

public record SensorReadingResponse(Long id, Long sensorId, Double value, Instant recordAt, String source) {
    public SensorReadingResponse(Long id, Long sensorId, Double value, Instant recordAt) {
        this(id, sensorId, value, recordAt, null);
    }
}
