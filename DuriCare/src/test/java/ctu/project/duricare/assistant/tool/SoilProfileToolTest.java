package ctu.project.duricare.assistant.tool;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.security.core.AuthenticationException;
import tools.jackson.databind.ObjectMapper;

import ctu.project.duricare.assistant.config.AuthorizedToolCallback;
import ctu.project.duricare.assistant.conversation.service.ToolInvocationRecorder;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.farm.service.FarmZoneScopeLookupAdapter;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.policy.ThresholdPolicy;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;
import ctu.project.duricare.telemetry.service.SoilProfileService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.from;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SoilProfileToolTest {
    @Test
    void soilToolUsesTrustedContextScopesQueriesAndRecordsOkEmptyAndRefusal() {
        var zones = mock(ZoneRepository.class);
        when(zones.findFarmIdByCode("OWN")).thenReturn(Optional.of(1L));
        when(zones.findFarmIdByCode("OTHER")).thenReturn(Optional.of(2L));
        var users = new CurrentUserContext(new FarmZoneScopeLookupAdapter(zones));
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
        when(rows.findHistoryForZoneTypes("OWN", SoilProfileService.TYPES, now.minus(Duration.ofDays(7)), now))
                .thenReturn(List.of(a, b));
        var recorder = new ToolInvocationRecorder("TEST-soil");
        var context = new ToolContext(Map.of(CurrentUserContext.TOOL_CONTEXT_KEY,
                new CurrentUserContext.Identity("TEST-owner", Role.OWNER, 1L, false),
                ToolInvocationRecorder.CONTEXT_KEY, recorder));
        var callback = new AuthorizedToolCallback(ToolCallbacks.from(new SoilProfileTool(users, service))[0], users);
        var json = new ObjectMapper();
        var result = json.readTree(callback.call("{\"zoneCode\":\"OWN\"}", context));
        assertThat(result.path("ph").path("latest").path("value").asDouble()).isEqualTo(9);
        assertThat(result.path("ph").path("latest").path("recordedAt").asText()).isEqualTo(now.toString());
        assertThat(result.path("ph").path("sevenDays").path("points").asInt()).isEqualTo(2);
        assertThat(result.path("ph").path("sevenDays").path("min").asDouble()).isEqualTo(7);
        assertThat(result.path("ph").path("sevenDays").path("max").asDouble()).isEqualTo(9);
        assertThat(result.path("ph").path("sevenDays").path("mean").asDouble()).isEqualTo(8);
        assertThat(callback.call("{\"zoneCode\":\"OTHER\"}", context)).contains(CurrentUserContext.TOOL_REFUSAL);
        verify(rows, never()).findLatestForZoneTypes(eq("OTHER"), any());
        assertThatThrownBy(() -> service.getSoilProfile("OWN")).isInstanceOf(AuthenticationException.class);
        when(rows.findLatestForZoneTypes("OWN", SoilProfileService.TYPES)).thenReturn(List.of());
        callback.call("{\"zoneCode\":\"OWN\"}", context);
        assertThat(recorder.snapshot()).extracting(ToolInvocationRecorder.Invocation::outcome).containsExactly(
                ToolInvocationRecorder.Outcome.OK, ToolInvocationRecorder.Outcome.DENIED,
                ToolInvocationRecorder.Outcome.EMPTY);
    }
}
