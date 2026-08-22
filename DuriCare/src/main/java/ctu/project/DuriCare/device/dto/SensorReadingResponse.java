package ctu.project.DuriCare.device.dto;

import java.time.Instant;

public record SensorReadingResponse(Long id, Long sensorId, Double value, Instant recordAt) {
}
