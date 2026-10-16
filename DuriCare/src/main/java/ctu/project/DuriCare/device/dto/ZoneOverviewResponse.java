package ctu.project.DuriCare.device.dto;

import java.time.LocalDate;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

import ctu.project.DuriCare.device.enums.GrowthStage;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ZoneOverviewResponse(
        String code,
        String name,
        GrowthStage growthStage,
        String variety,
        LocalDate plantingDate,
        ZoneMetricsResponse metrics,
        ZoneAlertCountsResponse alerts,
        List<TrendPoint> soilMoistureTrend,
        Double observedCadenceSeconds) {

    public ZoneOverviewResponse(String code, String name, GrowthStage growthStage, String variety,
            LocalDate plantingDate, ZoneMetricsResponse metrics, ZoneAlertCountsResponse alerts, List<TrendPoint> soilMoistureTrend) {
        this(code, name, growthStage, variety, plantingDate, metrics, alerts, soilMoistureTrend, null);
    }

    public ZoneOverviewResponse(
            String code,
            String name,
            GrowthStage growthStage,
            String variety,
            LocalDate plantingDate,
            ZoneMetricsResponse metrics,
            ZoneAlertCountsResponse alerts) {
        this(code, name, growthStage, variety, plantingDate, metrics, alerts, null, null);
    }
}
