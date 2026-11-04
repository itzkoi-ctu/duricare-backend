package ctu.project.DuriCare.device.dto;

public record SoilProfileResponse(SoilMetricResponse ph, SoilMetricResponse ec, SoilMetricResponse n,
                                  SoilMetricResponse p, SoilMetricResponse k) {
}
