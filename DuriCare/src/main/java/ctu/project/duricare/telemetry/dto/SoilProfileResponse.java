package ctu.project.duricare.telemetry.dto;

public record SoilProfileResponse(SoilMetricResponse ph, SoilMetricResponse ec, SoilMetricResponse n,
        SoilMetricResponse p, SoilMetricResponse k) {
}
