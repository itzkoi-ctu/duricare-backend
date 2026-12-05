package ctu.project.duricare.assistant.service;

import java.util.List;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import ctu.project.duricare.alerting.service.AssessmentEvidenceService;
import ctu.project.duricare.assistant.config.DuriCareToolRegistry;
import ctu.project.duricare.assistant.dto.SensorSnapshot;
import ctu.project.duricare.assistant.tool.AlertTool;
import ctu.project.duricare.assistant.tool.CareHistoryTool;
import ctu.project.duricare.assistant.tool.KnowledgeSearchTool;
import ctu.project.duricare.assistant.tool.MoistureTrendTool;
import ctu.project.duricare.assistant.tool.SensorDataTool;
import ctu.project.duricare.assistant.tool.SoilProfileTool;
import ctu.project.duricare.assistant.tool.WeatherTool;
import ctu.project.duricare.assistant.tool.ZoneProfileTool;
import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.identity.AuthTestSupport;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry.Tier;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry.Topic;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeHit;
import ctu.project.duricare.knowledge.retrieval.service.KnowledgeSearchService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AssessmentEvidenceServiceTest {
    @Test
    void usesRealToolComponentsAndIncludesRetrievedGuidanceAndCanonicalThreshold() {
        var sensors = mock(SensorDataTool.class);
        var weather = mock(WeatherTool.class);
        var knowledge = mock(KnowledgeSearchTool.class);
        var history = mock(CareHistoryTool.class);
        var alerts = mock(AlertTool.class);
        var profile = mock(ZoneProfileTool.class);
        var search = mock(KnowledgeSearchService.class);
        var trend = mock(MoistureTrendTool.class);
        var registry = new DuriCareToolRegistry(sensors, weather, knowledge, history, alerts, profile, trend,
                mock(SoilProfileTool.class), AuthTestSupport.adminContext());
        when(sensors.getSensorData("zoneA")).thenReturn(new SensorSnapshot(30.7, 64.5, 100.0, "zoneA"));
        when(search.search(anyString(), eq(GrowthStage.RA_HOA), eq(Topic.IRRIGATION)))
                .thenReturn(List.of(new KnowledgeHit("irrigation-ra-hoa", "Ra hoa: độ ẩm đất 70–80%.", null,
                        Tier.UNKNOWN, null, .8, .5, .71)));
        var evidence = new AssessmentEvidenceService(registry, new ObjectMapper(), search).collect("zoneA",
                GrowthStage.RA_HOA);
        assertThat(registry.getCallbacks().stream().map(t -> t.getToolDefinition().name()).toList())
                .containsExactlyInAnyOrder("getSensorData", "getWeather", "searchKnowledge", "getCareHistory",
                        "getAlerts", "getZoneProfile", "getMoistureTrend", "getSoilProfile");
        verify(trend).getMoistureTrend("zoneA", null);
        assertThat(evidence.promptContext()).contains("30.7", "64.5", "100.0", "70–80%", "\"minPercent\":70.0",
                "\"maxPercent\":80.0");
        var order = inOrder(alerts, sensors, search, weather, history);
        order.verify(alerts).getAlerts("zoneA");
        order.verify(sensors).getSensorData("zoneA");
        order.verify(search).search(contains("RA_HOA"), eq(GrowthStage.RA_HOA), eq(Topic.IRRIGATION));
        order.verify(weather).getWeather("zoneA");
        order.verify(history).getCareHistory("zoneA", null);
    }
}
