package ctu.project.DuriCare.device.dto;

import ctu.project.DuriCare.device.enums.SensorType;

public record SensorResponse(Long id, String zoneCode, SensorType type, String unit) {
}
