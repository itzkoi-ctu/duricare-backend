package ctu.project.duricare.overview.dto;

import java.time.LocalDate;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.telemetry.dto.SoilProfileResponse;
import ctu.project.duricare.telemetry.dto.TrendPoint;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ZoneOverviewResponse(String code, String name, GrowthStage growthStage, String variety,
        LocalDate plantingDate, ZoneMetricsResponse metrics, ZoneAlertCountsResponse alerts,
        List<TrendPoint> soilMoistureTrend, Double observedCadenceSeconds, SoilProfileResponse soilProfile) {

    public ZoneOverviewResponse(String code, String name, GrowthStage growthStage, String variety,
            LocalDate plantingDate, ZoneMetricsResponse metrics, ZoneAlertCountsResponse alerts,
            List<TrendPoint> soilMoistureTrend, Double observedCadenceSeconds) {
        this(code, name, growthStage, variety, plantingDate, metrics, alerts, soilMoistureTrend, observedCadenceSeconds,
                null);
    }

    public ZoneOverviewResponse(String code, String name, GrowthStage growthStage, String variety,
            LocalDate plantingDate, ZoneMetricsResponse metrics, ZoneAlertCountsResponse alerts,
            List<TrendPoint> soilMoistureTrend) {
        this(code, name, growthStage, variety, plantingDate, metrics, alerts, soilMoistureTrend, null, null);
    }

    public ZoneOverviewResponse(String code, String name, GrowthStage growthStage, String variety,
            LocalDate plantingDate, ZoneMetricsResponse metrics, ZoneAlertCountsResponse alerts) {
        this(code, name, growthStage, variety, plantingDate, metrics, alerts, null, null, null);
    }
}
