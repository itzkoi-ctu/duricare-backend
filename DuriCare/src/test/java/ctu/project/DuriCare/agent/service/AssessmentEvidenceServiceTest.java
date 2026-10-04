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
        var registry = new DuriCareToolRegistry(sensors, weather, knowledge, history, alerts, ctu.project.DuriCare.auth.AuthTestSupport.adminContext());
        when(sensors.getSensorData("zoneA")).thenReturn(new SensorSnapshot(30.7, 64.5, 100.0, "zoneA"));
        when(knowledge.searchKnowledge(anyString())).thenReturn(List.of("Ra hoa: độ ẩm đất 70–80%."));
        var evidence = new AssessmentEvidenceService(registry, new ObjectMapper()).collect("zoneA", GrowthStage.RA_HOA);
        assertThat(registry.getCallbacks().stream().map(t -> t.getToolDefinition().name()).toList())
                .containsExactlyInAnyOrder("getSensorData", "getWeather", "searchKnowledge", "getCareHistory", "getAlerts");
        assertThat(evidence.promptContext()).contains("30.7", "64.5", "100.0", "70–80%", "\"minPercent\":70.0", "\"maxPercent\":80.0");
        var order = inOrder(alerts, sensors, knowledge, weather, history);
        order.verify(alerts).getAlerts("zoneA");
        order.verify(sensors).getSensorData("zoneA");
        order.verify(knowledge).searchKnowledge(contains("RA_HOA"));
        order.verify(weather).getWeather("zoneA");
        order.verify(history).getCareHistory("zoneA", null);
    }
}
