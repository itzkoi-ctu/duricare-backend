package ctu.project.DuriCare.agent.service;

import java.util.List;

import ctu.project.DuriCare.agent.config.DuriCareToolRegistry;
import ctu.project.DuriCare.agent.tool.*;
import ctu.project.DuriCare.device.enums.GrowthStage;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class AssessmentEvidenceServiceTest {
    @Test
    void usesRealToolComponentsAndIncludesRetrievedGuidanceAndCanonicalThreshold() {
        var sensors = mock(SensorDataTool.class);
        var weather = mock(WeatherTool.class);
        var knowledge = mock(KnowledgeSearchTool.class);
        var history = mock(CareHistoryTool.class);
        var alerts = mock(AlertTool.class);
        var profile = mock(ZoneProfileTool.class);
        var search = mock(ctu.project.DuriCare.agent.knowledge.KnowledgeSearchService.class);
        var trend = mock(MoistureTrendTool.class);
        var registry = new DuriCareToolRegistry(sensors, weather, knowledge, history, alerts, profile, trend,
                mock(ctu.project.DuriCare.agent.tool.SoilProfileTool.class), ctu.project.DuriCare.auth.AuthTestSupport.adminContext());
        when(sensors.getSensorData("zoneA")).thenReturn(new SensorSnapshot(30.7, 64.5, 100.0, "zoneA"));
        when(search.search(anyString(), eq(GrowthStage.RA_HOA), eq(ctu.project.DuriCare.agent.knowledge.KnowledgeEntry.Topic.IRRIGATION)))
                .thenReturn(List.of(new ctu.project.DuriCare.agent.knowledge.KnowledgeHit("irrigation-ra-hoa", "Ra hoa: độ ẩm đất 70–80%.", null,
                        ctu.project.DuriCare.agent.knowledge.KnowledgeEntry.Tier.UNKNOWN, null, .8, .5, .71)));
        var evidence = new AssessmentEvidenceService(registry, new ObjectMapper(), search).collect("zoneA", GrowthStage.RA_HOA);
        assertThat(registry.getCallbacks().stream().map(t -> t.getToolDefinition().name()).toList())
                .containsExactlyInAnyOrder("getSensorData", "getWeather", "searchKnowledge", "getCareHistory", "getAlerts", "getZoneProfile", "getMoistureTrend", "getSoilProfile");
        verify(trend).getMoistureTrend("zoneA", null);
        assertThat(evidence.promptContext()).contains("30.7", "64.5", "100.0", "70–80%", "\"minPercent\":70.0", "\"maxPercent\":80.0");
        var order = inOrder(alerts, sensors, search, weather, history);
        order.verify(alerts).getAlerts("zoneA");
        order.verify(sensors).getSensorData("zoneA");
        order.verify(search).search(contains("RA_HOA"), eq(GrowthStage.RA_HOA), eq(ctu.project.DuriCare.agent.knowledge.KnowledgeEntry.Topic.IRRIGATION));
        order.verify(weather).getWeather("zoneA");
        order.verify(history).getCareHistory("zoneA", null);
    }
}
