package ctu.project.duricare.telemetry.analytics;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.support.ToolCallbacks;

import ctu.project.duricare.assistant.config.AuthorizedToolCallback;
import ctu.project.duricare.assistant.conversation.service.ToolInvocationRecorder;
import ctu.project.duricare.assistant.tool.MoistureTrendTool;
import ctu.project.duricare.farm.entity.Tree;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.farm.repository.TreeRepository;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.farm.service.FarmZoneScopeLookupAdapter;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.telemetry.analytics.service.IMoistureTrendService;
import ctu.project.duricare.telemetry.analytics.service.MoistureTrendAnalyzer;
import ctu.project.duricare.telemetry.analytics.service.MoistureTrendService;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.policy.ThresholdPolicy;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.assertj.core.api.Assertions.from;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MoistureTrendServiceTest {
    @Test
    void serviceUsesCanonicalStageTargetsAndChecksAccessBeforeReadingData() {
        var zones = mock(ZoneRepository.class);
        var trees = mock(TreeRepository.class);
        var readings = mock(SensorReadingRepository.class);
        var users = mock(CurrentUserContext.class);
        var policy = spy(new ThresholdPolicy());
        var analyzer = new MoistureTrendAnalyzer(MoistureTrendAnalyzerTest.hourlyProperties(),
                Clock.fixed(MoistureTrendAnalyzerTest.NOW, ZoneOffset.UTC));
        var service = new MoistureTrendService(readings, zones, trees, policy, users, analyzer);
        var zone = new Zone();
        zone.setId(1L);
        var tree = new Tree();
        tree.setId(3L);
        tree.setGrowthStage(GrowthStage.RA_HOA);
        when(zones.findByCode("TEST")).thenReturn(Optional.of(zone));
        when(trees.findByZoneId(1L)).thenReturn(List.of(tree));
        var result = service.analyze("TEST", 48);
        assertThat(result.targetMin()).isEqualTo(70);
        verify(policy).getSoilMoistureRange(GrowthStage.RA_HOA);
        var order = inOrder(users, readings);
        order.verify(users).assertZoneAccess("TEST");
        order.verify(readings).findBySensorZoneCodeAndSensorTypeAndRecordAtBetweenOrderByRecordAtAsc(eq("TEST"),
                eq(SensorType.SOIL_MOISTURE), any(), eq(MoistureTrendAnalyzerTest.NOW), any());
        clearInvocations(readings);
        doThrow(new ForbiddenException()).when(users).assertZoneAccess("OTHER");
        assertThatThrownBy(() -> service.analyze("OTHER", 48)).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(readings);
    }

    @Test
    void trustedToolContextIsFarmScopedAndRecorderStoresOnlyArgumentsAndOutcome() {
        var zones = mock(ZoneRepository.class);
        when(zones.findFarmIdByCode("OWN")).thenReturn(Optional.of(1L));
        when(zones.findFarmIdByCode("OTHER")).thenReturn(Optional.of(2L));
        var users = new CurrentUserContext(new FarmZoneScopeLookupAdapter(zones));
        var service = mock(IMoistureTrendService.class);
        var analyzer = new MoistureTrendAnalyzer(MoistureTrendAnalyzerTest.hourlyProperties(),
                Clock.fixed(MoistureTrendAnalyzerTest.NOW, ZoneOffset.UTC));
        when(service.analyze("OWN", 48)).thenReturn(analyzer.analyze(MoistureTrendAnalyzerTest.linear(48, 66, -.5),
                60.0, 80.0, GrowthStage.PHAT_TRIEN_TRAI, 48));
        var recorder = new ToolInvocationRecorder("TEST-moisture");
        var callback = new AuthorizedToolCallback(ToolCallbacks.from(new MoistureTrendTool(users, service))[0], users);
        var context = new ToolContext(Map.of(CurrentUserContext.TOOL_CONTEXT_KEY,
                new CurrentUserContext.Identity("owner@test", Role.OWNER, 1L, false),
                ToolInvocationRecorder.CONTEXT_KEY, recorder));
        assertThat(callback.call("{\"zoneCode\":\"OWN\",\"windowHours\":48}", context)).contains("DRYING", "12.0");
        assertThat(callback.call("{\"zoneCode\":\"OTHER\",\"windowHours\":48}", context))
                .contains(CurrentUserContext.TOOL_REFUSAL);
        verify(service, never()).analyze(eq("OTHER"), any());
        assertThat(recorder.snapshot()).extracting(ToolInvocationRecorder.Invocation::outcome)
                .containsExactly(ToolInvocationRecorder.Outcome.OK, ToolInvocationRecorder.Outcome.DENIED);
        assertThat(recorder.snapshot().get(0).arguments()).containsOnly(Map.entry("zoneCode", "OWN"),
                Map.entry("windowHours", 48));
        when(service.analyze("OWN", null))
                .thenReturn(analyzer.analyze(List.of(), 60.0, 80.0, GrowthStage.PHAT_TRIEN_TRAI, null));
        callback.call("{\"zoneCode\":\"OWN\"}", context);
        assertThat(recorder.snapshot().get(2).outcome()).isEqualTo(ToolInvocationRecorder.Outcome.EMPTY);
    }
}
