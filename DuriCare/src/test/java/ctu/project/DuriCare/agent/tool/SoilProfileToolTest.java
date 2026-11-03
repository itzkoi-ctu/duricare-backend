package ctu.project.DuriCare.agent.tool;

import java.time.*;
import java.util.*;

import ctu.project.DuriCare.auth.*;
import ctu.project.DuriCare.agent.config.AuthorizedToolCallback;
import ctu.project.DuriCare.agent.conversation.ToolInvocationRecorder;
import ctu.project.DuriCare.device.alert.ThresholdPolicy;
import ctu.project.DuriCare.device.entity.*;
import ctu.project.DuriCare.device.enums.SensorType;
import ctu.project.DuriCare.device.repository.*;
import ctu.project.DuriCare.device.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.support.ToolCallbacks;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SoilProfileToolTest {
    @Test
    void soilToolUsesTrustedContextScopesQueriesAndRecordsOkEmptyAndRefusal() {
        var zones = mock(ZoneRepository.class);
        when(zones.findFarmIdByCode("OWN")).thenReturn(Optional.of(1L));
        when(zones.findFarmIdByCode("OTHER")).thenReturn(Optional.of(2L));
        var users = new CurrentUserContext(zones);
        var rows = mock(SensorReadingRepository.class);
        Instant now = Instant.parse("2026-10-17T06:00:00Z");
        var service = new SoilProfileService(users, rows, new ThresholdPolicy(), Clock.fixed(now, ZoneOffset.UTC));
        var sensor = new Sensor();
        sensor.setId(1L);
        sensor.setType(SensorType.SOIL_PH);
        sensor.setUnit("NONE");
        var a = new SensorReading();
        a.setSensor(sensor);
        a.setValue(7.0);
        a.setRecordAt(now.minusSeconds(60));
        a.setSource("IOTLAB");
        var b = new SensorReading();
        b.setSensor(sensor);
        b.setValue(9.0);
        b.setRecordAt(now);
        b.setSource("IOTLAB");
        when(rows.findLatestForZoneTypes("OWN", SoilProfileService.TYPES)).thenReturn(List.of(b));
        when(rows.findHistoryForZoneTypes("OWN", SoilProfileService.TYPES, now.minus(Duration.ofDays(7)), now)).thenReturn(List.of(a, b));
        var recorder = new ToolInvocationRecorder("TEST-soil");
        var context = new ToolContext(Map.of(CurrentUserContext.TOOL_CONTEXT_KEY,
                new CurrentUserContext.Identity("TEST-owner", Role.OWNER, 1L, false), ToolInvocationRecorder.CONTEXT_KEY, recorder));
        var callback = new AuthorizedToolCallback(ToolCallbacks.from(new SoilProfileTool(users, service))[0], users);
        var json = new tools.jackson.databind.ObjectMapper();
        var result = json.readTree(callback.call("{\"zoneCode\":\"OWN\"}", context));
        assertThat(result.path("ph").path("latest").path("value").asDouble()).isEqualTo(9);
        assertThat(result.path("ph").path("latest").path("recordedAt").asText()).isEqualTo(now.toString());
        assertThat(result.path("ph").path("sevenDays").path("points").asInt()).isEqualTo(2);
        assertThat(result.path("ph").path("sevenDays").path("min").asDouble()).isEqualTo(7);
        assertThat(result.path("ph").path("sevenDays").path("max").asDouble()).isEqualTo(9);
        assertThat(result.path("ph").path("sevenDays").path("mean").asDouble()).isEqualTo(8);
        assertThat(callback.call("{\"zoneCode\":\"OTHER\"}", context)).contains(CurrentUserContext.TOOL_REFUSAL);
        verify(rows, never()).findLatestForZoneTypes(eq("OTHER"), any());
        assertThatThrownBy(() -> service.getSoilProfile("OWN")).isInstanceOf(org.springframework.security.core.AuthenticationException.class);
        when(rows.findLatestForZoneTypes("OWN", SoilProfileService.TYPES)).thenReturn(List.of());
        callback.call("{\"zoneCode\":\"OWN\"}", context);
        assertThat(recorder.snapshot()).extracting(ToolInvocationRecorder.Invocation::outcome)
                .containsExactly(ToolInvocationRecorder.Outcome.OK, ToolInvocationRecorder.Outcome.DENIED, ToolInvocationRecorder.Outcome.EMPTY);
    }
}
