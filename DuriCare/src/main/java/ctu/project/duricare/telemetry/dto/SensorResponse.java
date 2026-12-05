package ctu.project.duricare.telemetry.dto;

public record SensorResponse(Long id, String zoneCode, SensorType type, String unit) {
}
