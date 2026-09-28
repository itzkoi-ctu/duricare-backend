package ctu.project.DuriCare.device.dto;

import java.time.Instant;
import java.util.List;

public record OverviewResponse(
        String farmName,
        Instant generatedAt,
        int totalUnresolvedAlerts,
        WeatherResponse weather,
        List<ZoneOverviewResponse> zones,
        LatestInsightResponse latestInsight) {

    public OverviewResponse(
            String farmName,
            Instant generatedAt,
            int totalUnresolvedAlerts,
            List<ZoneOverviewResponse> zones,
            LatestInsightResponse latestInsight) {
        this(farmName, generatedAt, totalUnresolvedAlerts, null, zones, latestInsight);
    }
}
