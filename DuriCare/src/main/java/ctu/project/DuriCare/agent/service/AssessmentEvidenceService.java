package ctu.project.DuriCare.agent.service;

import java.util.LinkedHashMap;
import java.util.List;

import ctu.project.DuriCare.agent.config.DuriCareToolRegistry;
import ctu.project.DuriCare.agent.tool.SensorSnapshot;
import ctu.project.DuriCare.device.alert.SoilThresholdTable;
import ctu.project.DuriCare.device.enums.GrowthStage;
import ctu.project.DuriCare.agent.knowledge.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
@Slf4j
public class AssessmentEvidenceService {
    private final DuriCareToolRegistry tools;
    private final ObjectMapper mapper;
    private final KnowledgeSearchService search;

    public record Evidence(SensorSnapshot sensors, String promptContext, List<KnowledgeHit> knowledge,
                           ctu.project.DuriCare.device.analytics.MoistureTrendResult trend, java.util.UUID weatherReceiptId) {
        public Evidence(SensorSnapshot sensors, String promptContext, List<KnowledgeHit> knowledge,
                        ctu.project.DuriCare.device.analytics.MoistureTrendResult trend) {
            this(sensors, promptContext, knowledge, trend, null);
        }
        public Evidence(SensorSnapshot sensors, String promptContext, List<KnowledgeHit> knowledge) {
            this(sensors, promptContext, knowledge, null);
        }

        public Evidence(SensorSnapshot sensors, String promptContext) {
            this(sensors, promptContext, List.of());
        }
    }


    public Evidence collect(String zoneCode, GrowthStage stage) {
        var alerts = tools.getAlerts().getAlerts(zoneCode);
        var sensors = tools.getSensors().getSensorData(zoneCode);
        String query = "Ngưỡng độ ẩm đất sầu riêng giai đoạn "
                + (stage == null ? "chưa xác định" : stage.name() + " (" + stage.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ') + ")");
        List<KnowledgeHit> knowledge = search.search(query, stage, KnowledgeEntry.Topic.IRRIGATION);
        var weatherEvidence = tools.getWeatherEvidence() == null ? null : tools.getWeatherEvidence().getWeatherEvidence(zoneCode);
        var weather = tools.getWeatherEvidence() == null ? tools.getWeather().getWeather(zoneCode) : null;
        var history = tools.getHistory().getCareHistory(zoneCode, null);
        var range = stage == null ? null : SoilThresholdTable.get(stage);
        var evidence = new LinkedHashMap<String, Object>();
        evidence.put("zoneCode", zoneCode);
        evidence.put("growthStageFromDatabase", stage);
        evidence.put("getZoneProfile", tools.getProfile().getZoneProfile(zoneCode));
        evidence.put("getAlerts", alerts);
        evidence.put("getSensorDataLatestStoredValues", sensors);
        evidence.put("searchKnowledgeQuery", query);
        evidence.put("searchKnowledge", knowledge);
        evidence.put("SoilThresholdTableCrossCheck", range);
        if (tools.getWeatherEvidence() == null) evidence.put("getWeather", weather);
        else evidence.put("getWeatherEvidence", weatherEvidence);
        evidence.put("getCareHistory", history);
        Object trendOutput = tools.getTrend().getMoistureTrend(zoneCode, null);
        evidence.put("getMoistureTrend", trendOutput);
        var trend = trendOutput instanceof ctu.project.DuriCare.device.analytics.MoistureTrendResult value ? value : null;
        log.info("Agent evidence zone={} sensors={} soilThreshold={} knowledgePassages={}", zoneCode, sensors, range, knowledge);
        return new Evidence(sensors, mapper.writeValueAsString(evidence), knowledge, trend,
                weatherEvidence == null ? null : weatherEvidence.receiptId());
    }
}
