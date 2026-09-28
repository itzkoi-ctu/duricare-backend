package ctu.project.DuriCare.device.dto;

public record ZoneMetricsResponse(
        MetricResponse temperature,
        MetricResponse humidity,
        MetricResponse soilMoisture) {
}
