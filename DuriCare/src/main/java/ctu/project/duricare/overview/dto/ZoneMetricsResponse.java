package ctu.project.duricare.overview.dto;

public record ZoneMetricsResponse(MetricResponse temperature, MetricResponse humidity, MetricResponse soilMoisture) {
}
