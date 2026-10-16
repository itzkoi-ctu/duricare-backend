package ctu.project.DuriCare.agent.conversation;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import ctu.project.DuriCare.agent.config.AuthorizedToolCallback;
import ctu.project.DuriCare.auth.AuthTestSupport;

import java.util.Map;

import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;

class ToolInvocationRecorderTest {
    @Test
    void capturesArgumentsAndOutcomesIncludingDenialWithoutPersistingPayloadOrExtraSecrets() {
        var recorder = new ToolInvocationRecorder("TEST-recorder");
        recorder.record("getSensorData", "{\"zoneCode\":\"zoneA\",\"apiKey\":\"secret\"}", "{\"soilMoisture\":100,\"zoneCode\":\"zoneA\"}");
        recorder.record("getAlerts", "{\"zoneCode\":\"zoneA\"}", "[]");
        recorder.record("getCareHistory", "{\"zoneCode\":\"other\",\"limit\":5}", "[{\"error\":\"Không có quyền truy cập khu vực này\"}]");
        recorder.record("getWeather", "{\"zoneCode\":\"zoneA\"}", "{\"currentTemperature\":null,\"totalRainfallMm\":null}");
        assertThat(recorder.snapshot()).extracting(ToolInvocationRecorder.Invocation::outcome)
                .containsExactly(ToolInvocationRecorder.Outcome.OK, ToolInvocationRecorder.Outcome.EMPTY,
                        ToolInvocationRecorder.Outcome.DENIED, ToolInvocationRecorder.Outcome.EMPTY);
        assertThat(recorder.snapshot().get(0).arguments()).containsOnly(Map.entry("zoneCode", "zoneA"));
        assertThat(recorder.snapshot().toString()).doesNotContain("secret", "100");
    }

    @Test
    void sharedCallbackRecordsEachInvocationAndSchedulerWithoutRecorderIsUnaffected() {
        var delegate = mock(org.springframework.ai.tool.ToolCallback.class);
        when(delegate.getToolDefinition()).thenReturn(org.springframework.ai.tool.definition.ToolDefinition.builder()
                .name("getAlerts").description("test").inputSchema("{}").build());
        var recorder = new ToolInvocationRecorder("TEST-wrapper");
        var context = new ToolContext(Map.of(ToolInvocationRecorder.CONTEXT_KEY, recorder));
        when(delegate.call("{}", context)).thenReturn("[]");
        var callback = new AuthorizedToolCallback(delegate, AuthTestSupport.adminContext());
        assertThat(callback.call("{}", context)).isEqualTo("[]");
        assertThat(recorder.snapshot()).hasSize(1);
        callback.call("{}", new ToolContext(Map.of()));
        assertThat(recorder.snapshot()).hasSize(1);
    }
}
