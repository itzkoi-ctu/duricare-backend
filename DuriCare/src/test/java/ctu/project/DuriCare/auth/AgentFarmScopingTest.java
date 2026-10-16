package ctu.project.DuriCare.auth;

import ctu.project.DuriCare.agent.config.AuthorizedToolCallback;
import ctu.project.DuriCare.agent.tool.*;
import ctu.project.DuriCare.agent.scheduler.AgenticAlertScheduler;
import ctu.project.DuriCare.agent.service.*;
import ctu.project.DuriCare.agent.dto.AgenticAssessment;
import ctu.project.DuriCare.device.repository.*;
import ctu.project.DuriCare.device.service.*;
import ctu.project.DuriCare.device.entity.*;
import ctu.project.DuriCare.notification.NotificationSender;
import org.junit.jupiter.api.*;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.*;
import java.util.concurrent.CompletableFuture;

import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;

class AgentFarmScopingTest {
    final ZoneRepository zones = mock(ZoneRepository.class);
    final CurrentUserContext users = new CurrentUserContext(zones);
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
        try (var scope = users.withIdentity(new CurrentUserContext.Identity("owner@test.invalid", Role.OWNER, 1L, false))) {
            assertThat(sensorTool.getSensorData("OTHER").error()).isEqualTo(CurrentUserContext.TOOL_REFUSAL);
            assertThat(new WeatherTool(zones, weather, users).getWeather("OTHER").error()).isEqualTo(CurrentUserContext.TOOL_REFUSAL);
            assertThat(new CareHistoryTool(zones, care, users).getCareHistory("OTHER", 5).get(0).error()).isEqualTo(CurrentUserContext.TOOL_REFUSAL);
            assertThat(new AlertTool(zones, alerts, users).getAlerts("OTHER").get(0).error()).isEqualTo(CurrentUserContext.TOOL_REFUSAL);
            assertThat(new ZoneProfileTool(zones, profileTrees, new ctu.project.DuriCare.device.alert.ThresholdPolicy(), users)
                    .getZoneProfile("OTHER").error()).isEqualTo(CurrentUserContext.TOOL_REFUSAL);
            verifyNoInteractions(readings, weather, care, alerts, profileTrees);
            verify(zones, never()).findByCode(any());
        }
    }

    @Test
    void missingContextFailsClosedAndAdminHasGlobalAccess() {
        assertThat(sensorTool.getSensorData("OWN").error()).isEqualTo(CurrentUserContext.TOOL_REFUSAL);
        verifyNoInteractions(readings);
        try (var scope = users.withIdentity(new CurrentUserContext.Identity("admin@test.invalid", Role.ADMIN, null, false))) {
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
        when(agent.assess(anyString(), anyList())).thenReturn(new AgentChatService.Result<>(new AgenticAssessment(false, null, "No new alert"), "gemini/test"));
        try (var caller = users.withIdentity(new CurrentUserContext.Identity("admin@test.invalid", Role.ADMIN, null, false))) {
            new AgenticAlertScheduler(zones, alerts, trees, agent, sender, evidence, mock(AssessmentGroundingCheck.class), users).evaluateZones();
            assertThat(users.getCurrentUser().role()).isEqualTo(Role.ADMIN);
        }
        verify(evidence).collect("OWN", null);
        verify(evidence).collect("OTHER", null);
        verify(agent, times(2)).assess(anyString(), anyList());
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void exceptionalScopeAlsoRestoresCaller() {
        try (var caller = users.withIdentity(new CurrentUserContext.Identity("admin@test.invalid", Role.ADMIN, null, false))) {
            assertThatThrownBy(() -> {
                try (var scope = users.systemFarm(1L)) {
                    throw new IllegalStateException("test");
                }
            })
                    .isInstanceOf(IllegalStateException.class);
            assertThat(users.getCurrentUser().role()).isEqualTo(Role.ADMIN);
        }
    }
}
