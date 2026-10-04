package ctu.project.DuriCare.device.controller;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import ctu.project.DuriCare.device.dto.LatestInsightResponse;
import ctu.project.DuriCare.device.dto.MetricResponse;
import ctu.project.DuriCare.device.dto.OverviewResponse;
import ctu.project.DuriCare.device.dto.TrendPoint;
import ctu.project.DuriCare.device.dto.WeatherResponse;
import ctu.project.DuriCare.device.dto.ZoneAlertCountsResponse;
import ctu.project.DuriCare.device.dto.ZoneMetricsResponse;
import ctu.project.DuriCare.device.dto.ZoneOverviewResponse;
import ctu.project.DuriCare.device.enums.GrowthStage;
import ctu.project.DuriCare.device.enums.MetricStatus;
import ctu.project.DuriCare.device.service.OverviewService;

class OverviewControllerTest {
    private final OverviewService overviewService = mock(OverviewService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new OverviewController(overviewService, ctu.project.DuriCare.auth.AuthTestSupport.adminContext())).build();
    }

    @Test
    void getOverview_withoutTrendHours_returnsFullDtoAndOmitsSoilMoistureTrend() throws Exception {
        Instant now = Instant.parse("2026-09-28T12:00:00Z");

        MetricResponse temp = new MetricResponse(27.5, "C", now, MetricStatus.NORMAL, 24.0, 30.0);
        MetricResponse hum = new MetricResponse(80.0, "%", now, MetricStatus.NORMAL, 75.0, 85.0);
        MetricResponse soil = new MetricResponse(68.0, "%", now, MetricStatus.NORMAL, 65.0, 80.0);

        ZoneMetricsResponse metrics = new ZoneMetricsResponse(temp, hum, soil);
        ZoneAlertCountsResponse alertCounts = new ZoneAlertCountsResponse(2, 1);

        ZoneOverviewResponse zone = new ZoneOverviewResponse(
                "ZONE-01",
                "Khu A",
                GrowthStage.KIEN_THIET_CO_BAN,
                "Ri6",
                LocalDate.of(2023, 1, 15),
                metrics,
                alertCounts);

        LatestInsightResponse insight = new LatestInsightResponse("ZONE-01", "Cần tưới nước", now);
        WeatherResponse weather = new WeatherResponse(28.5, 76.0, 2, 50, 14.2, now, "Open-Meteo");

        OverviewResponse response = new OverviewResponse(
                "Nong Trai DuriCare",
                now,
                3,
                weather,
                List.of(zone),
                insight);

        when(overviewService.getOverview(1L, null)).thenReturn(response);

        mvc.perform(get("/api/overview"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.farmName").value("Nong Trai DuriCare"))
                .andExpect(jsonPath("$.generatedAt").value("2026-09-28T12:00:00Z"))
                .andExpect(jsonPath("$.totalUnresolvedAlerts").value(3))
                .andExpect(jsonPath("$.weather.temperature").value(28.5))
                .andExpect(jsonPath("$.weather.humidity").value(76.0))
                .andExpect(jsonPath("$.weather.weatherCode").value(2))
                .andExpect(jsonPath("$.weather.precipitationProbabilityToday").value(50))
                .andExpect(jsonPath("$.weather.expectedRainMm48h").value(14.2))
                .andExpect(jsonPath("$.weather.source").value("Open-Meteo"))
                .andExpect(jsonPath("$.latestInsight.zoneCode").value("ZONE-01"))
                .andExpect(jsonPath("$.latestInsight.message").value("Cần tưới nước"))
                .andExpect(jsonPath("$.latestInsight.createdAt").value("2026-09-28T12:00:00Z"))
                .andExpect(jsonPath("$.zones[0].code").value("ZONE-01"))
                .andExpect(jsonPath("$.zones[0].name").value("Khu A"))
                .andExpect(jsonPath("$.zones[0].soilMoistureTrend").doesNotExist());

        verify(overviewService).getOverview(1L, null);
    }

    @Test
    void getOverview_withTrendHours_returnsSoilMoistureTrend() throws Exception {
        Instant now = Instant.parse("2026-09-28T12:00:00Z");
        Instant t1 = Instant.parse("2026-09-28T10:00:00Z");
        Instant t2 = Instant.parse("2026-09-28T11:00:00Z");

        MetricResponse temp = new MetricResponse(27.5, "C", now, MetricStatus.NORMAL, 24.0, 30.0);
        MetricResponse hum = new MetricResponse(80.0, "%", now, MetricStatus.NORMAL, 75.0, 85.0);
        MetricResponse soil = new MetricResponse(68.0, "%", now, MetricStatus.NORMAL, 65.0, 80.0);
        ZoneMetricsResponse metrics = new ZoneMetricsResponse(temp, hum, soil);
        ZoneAlertCountsResponse alertCounts = new ZoneAlertCountsResponse(0, 0);

        List<TrendPoint> trend = List.of(new TrendPoint(t1, 65.2), new TrendPoint(t2, 64.8));

        ZoneOverviewResponse zone = new ZoneOverviewResponse(
                "ZONE-01",
                "Khu A",
                GrowthStage.KIEN_THIET_CO_BAN,
                "Ri6",
                LocalDate.of(2023, 1, 15),
                metrics,
                alertCounts,
                trend);

        OverviewResponse response = new OverviewResponse(
                "Nong Trai DuriCare",
                now,
                0,
                null,
                List.of(zone),
                null);

        when(overviewService.getOverview(1L, 24)).thenReturn(response);

        mvc.perform(get("/api/overview?trendHours=24"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.zones[0].soilMoistureTrend[0].t").value("2026-09-28T10:00:00Z"))
                .andExpect(jsonPath("$.zones[0].soilMoistureTrend[0].v").value(65.2))
                .andExpect(jsonPath("$.zones[0].soilMoistureTrend[1].t").value("2026-09-28T11:00:00Z"))
                .andExpect(jsonPath("$.zones[0].soilMoistureTrend[1].v").value(64.8));

        verify(overviewService).getOverview(1L, 24);
    }
}
