package ctu.project.duricare.identity;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.security.core.context.SecurityContextHolder;

import ctu.project.duricare.alerting.repository.AlertRepository;
import ctu.project.duricare.alerting.service.AgenticAlertEvaluationService;
import ctu.project.duricare.alerting.service.AssessmentEvidenceService;
import ctu.project.duricare.alerting.service.AssessmentGroundingCheck;
import ctu.project.duricare.assistant.config.AuthorizedToolCallback;
import ctu.project.duricare.assistant.dto.AgenticAssessment;
import ctu.project.duricare.assistant.dto.SensorSnapshot;
import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.assistant.tool.AlertTool;
import ctu.project.duricare.assistant.tool.CareHistoryTool;
import ctu.project.duricare.assistant.tool.SensorDataTool;
import ctu.project.duricare.assistant.tool.WeatherTool;
import ctu.project.duricare.assistant.tool.ZoneProfileTool;
import ctu.project.duricare.care.repository.CareLogRepository;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.repository.TreeRepository;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.farm.service.FarmZoneScopeLookupAdapter;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.notification.service.NotificationSender;
import ctu.project.duricare.telemetry.policy.ThresholdPolicy;
import ctu.project.duricare.telemetry.service.SensorReadingQueryService;
import ctu.project.duricare.weather.service.WeatherService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.from;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyList;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AgentFarmScopingTest {
    final ZoneRepository zones = mock(ZoneRepository.class);
    final CurrentUserContext users = new CurrentUserContext(new FarmZoneScopeLookupAdapter(zones));
    final SensorReadingQueryService readings = mock(SensorReadingQueryService.class);
    final WeatherService weather = mock(WeatherService.class);
    final CareLogRepository care = mock(CareLogRepository.class);
    final AlertRepository alerts = mock(AlertRepository.class);
    final SensorDataTool sensorTool = new SensorDataTool(readings, users);

    @BeforeEach
    void setup() {
        when(zones.findFarmIdByCode("OWN")).thenReturn(Optional.of(1L));
        when(zones.findFarmIdByCode("OTHER")).thenReturn(Optional.of(2L));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void fiveZoneToolsRefuseWithoutReadingProtectedData() {
        var profileTrees = mock(TreeRepository.class);
        try (var scope = users
                .withIdentity(new CurrentUserContext.Identity("owner@test.invalid", Role.OWNER, 1L, false))) {
            assertThat(sensorTool.getSensorData("OTHER").error()).isEqualTo(CurrentUserContext.TOOL_REFUSAL);
            assertThat(new WeatherTool(zones, weather, users).getWeather("OTHER").error())
                    .isEqualTo(CurrentUserContext.TOOL_REFUSAL);
            assertThat(new CareHistoryTool(zones, care, users).getCareHistory("OTHER", 5).get(0).error())
                    .isEqualTo(CurrentUserContext.TOOL_REFUSAL);
            assertThat(new AlertTool(zones, alerts, users).getAlerts("OTHER").get(0).error())
                    .isEqualTo(CurrentUserContext.TOOL_REFUSAL);
            assertThat(new ZoneProfileTool(zones, profileTrees, new ThresholdPolicy(), users).getZoneProfile("OTHER")
                    .error()).isEqualTo(CurrentUserContext.TOOL_REFUSAL);
            verifyNoInteractions(readings, weather, care, alerts, profileTrees);
            verify(zones, never()).findByCode(any());
        }
    }

    @Test
    void missingContextFailsClosedAndAdminHasGlobalAccess() {
        assertThat(sensorTool.getSensorData("OWN").error()).isEqualTo(CurrentUserContext.TOOL_REFUSAL);
        verifyNoInteractions(readings);
        try (var scope = users
                .withIdentity(new CurrentUserContext.Identity("admin@test.invalid", Role.ADMIN, null, false))) {
            users.assertZoneAccess("OTHER");
            users.assertFarmAccess(2L);
        }
    }

    @Test
    void callbackPropagatesTrustedIdentityToWorkerAndRestoresIt() {
        var callback = new AuthorizedToolCallback(ToolCallbacks.from(sensorTool)[0], users);
        var context = new ToolContext(Map.of(CurrentUserContext.TOOL_CONTEXT_KEY,
                new CurrentUserContext.Identity("owner@test.invalid", Role.OWNER, 1L, false)));
        String result = CompletableFuture.supplyAsync(() -> {
            SecurityContextHolder.clearContext();
            String output = callback.call("{\"zoneCode\":\"OTHER\"}", context);
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
            return output;
        }).join();
        assertThat(result).contains(CurrentUserContext.TOOL_REFUSAL).doesNotContain("42.42");
        verifyNoInteractions(readings);
    }

    @Test
    void schedulerEvaluatesBothFarmsWithDifferentScopesAndRestoresCaller() {
        var trees = mock(TreeRepository.class);
        var agent = mock(AgentChatService.class);
        var evidence = mock(AssessmentEvidenceService.class);
        var sender = mock(NotificationSender.class);
        Zone own = Zone.builder().id(1L).code("OWN").farm(Farm.builder().id(1L).build()).build();
        Zone other = Zone.builder().id(2L).code("OTHER").farm(Farm.builder().id(2L).build()).build();
        when(zones.findAll()).thenReturn(List.of(own, other));
        when(evidence.collect(anyString(), any())).thenAnswer(invocation -> {
            String code = invocation.getArgument(0);
            users.assertZoneAccess(code);
            assertThat(users.getCurrentUser().systemInvocation()).isTrue();
            String foreign = code.equals("OWN") ? "OTHER" : "OWN";
            assertThat(sensorTool.getSensorData(foreign).error()).isEqualTo(CurrentUserContext.TOOL_REFUSAL);
            return new AssessmentEvidenceService.Evidence(new SensorSnapshot(null, null, null, code), "context");
        });
        when(agent.assess(anyString(), anyList())).thenReturn(
                new AgentChatService.Result<>(new AgenticAssessment(false, null, "No new alert"), "gemini/test"));
        try (var caller = users
                .withIdentity(new CurrentUserContext.Identity("admin@test.invalid", Role.ADMIN, null, false))) {
            new AgenticAlertEvaluationService(zones, alerts, trees, agent, sender, evidence,
                    mock(AssessmentGroundingCheck.class), users).evaluateZones();
            assertThat(users.getCurrentUser().role()).isEqualTo(Role.ADMIN);
        }
        verify(evidence).collect("OWN", null);
        verify(evidence).collect("OTHER", null);
        verify(agent, times(2)).assess(anyString(), anyList());
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void exceptionalScopeAlsoRestoresCaller() {
        try (var caller = users
                .withIdentity(new CurrentUserContext.Identity("admin@test.invalid", Role.ADMIN, null, false))) {
            assertThatThrownBy(() -> {
                try (var scope = users.systemFarm(1L)) {
                    throw new IllegalStateException("test");
                }
            }).isInstanceOf(IllegalStateException.class);
            assertThat(users.getCurrentUser().role()).isEqualTo(Role.ADMIN);
        }
    }
}
