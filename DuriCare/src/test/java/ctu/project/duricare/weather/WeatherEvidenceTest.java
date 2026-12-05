package ctu.project.duricare.weather;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import com.google.genai.errors.ApiException;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage.ToolResponse;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.deepseek.DeepSeekChatOptions;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.beans.factory.ObjectProvider;

import ctu.project.duricare.assistant.config.AgentSystemPrompt;
import ctu.project.duricare.assistant.config.AuthorizedToolCallback;
import ctu.project.duricare.assistant.config.DuriCareToolRegistry;
import ctu.project.duricare.assistant.conversation.service.ToolInvocationRecorder;
import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.assistant.service.ChatScopeTestSupport;
import ctu.project.duricare.assistant.service.DeepSeekChatErrorHandler;
import ctu.project.duricare.assistant.service.GeminiQuotaGuard;
import ctu.project.duricare.assistant.tool.AlertTool;
import ctu.project.duricare.assistant.tool.CareHistoryTool;
import ctu.project.duricare.assistant.tool.KnowledgeSearchTool;
import ctu.project.duricare.assistant.tool.MoistureTrendTool;
import ctu.project.duricare.assistant.tool.SensorDataTool;
import ctu.project.duricare.assistant.tool.SoilProfileTool;
import ctu.project.duricare.assistant.tool.WeatherEvidenceTool;
import ctu.project.duricare.assistant.tool.WeatherTool;
import ctu.project.duricare.assistant.tool.ZoneProfileTool;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.farm.service.FarmZoneScopeLookupAdapter;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry.Tier;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeHit;
import ctu.project.duricare.weather.config.WeatherSettings;
import ctu.project.duricare.weather.exception.WeatherFailure;
import ctu.project.duricare.weather.service.IWeatherHistoryService;
import ctu.project.duricare.weather.service.WeatherAggregator;
import ctu.project.duricare.weather.service.WeatherJson;

import static ctu.project.duricare.weather.dto.WeatherRequests.EvidenceReceipt;
import static ctu.project.duricare.weather.dto.WeatherTypes.Kind;
import static ctu.project.duricare.weather.dto.WeatherTypes.Location;
import static ctu.project.duricare.weather.dto.WeatherTypes.Window;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.startsWith;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WeatherEvidenceTest {
    ZoneRepository zones = mock(ZoneRepository.class);
    CurrentUserContext users = new CurrentUserContext(new FarmZoneScopeLookupAdapter(zones));
    IWeatherHistoryService service = mock(IWeatherHistoryService.class);
    @BeforeEach
    void setup() {
        when(zones.findFarmIdByCode("TEST-WX")).thenReturn(Optional.of(1L));
        when(zones.findFarmIdByCode("OTHER-WX")).thenReturn(Optional.of(2L));
    }
    CurrentUserContext.Scope owner() {
        return users.withIdentity(new CurrentUserContext.Identity("TEST-owner@weather.invalid", Role.OWNER, 1L, false));
    }
    EvidenceReceipt receipt() {
        var now = Instant.parse("2026-11-14T12:00:00Z");
        var loc = new Location(UUID.randomUUID(), 1, 1, 10, 105, true);
        var past = new Window(now.minusSeconds(86400), now);
        var future = new Window(now, now.plusSeconds(48 * 3600));
        var history = WeatherAggregator.summarize(loc, true, Kind.HISTORICAL_FORECAST, past, now, now, List.of());
        var forecast = WeatherAggregator.summarize(loc, true, Kind.FORECAST, future, now, now, List.of());
        return new EvidenceReceipt(UUID.randomUUID(), now, 1, 1, "a".repeat(64), now, List.of(history, forecast),
                List.of(), "WX-SUM-1", "b".repeat(64));
    }
    @Test
    void authorizedZonesShareFarmReceiptAndForeignZoneDeniesBeforeQuery() {
        var receipt = receipt();
        when(service.evidence(eq(1L), any(), any())).thenReturn(receipt);
        var tool = new WeatherEvidenceTool(users, zones, service);
        try (var scope = owner()) {
            var result = tool.getWeatherEvidence("TEST-WX");
            assertEquals(receipt.receiptId(), result.receiptId());
            assertEquals(2, result.windows().size());
            assertEquals(Kind.HISTORICAL_FORECAST, result.windows().get(0).source().kind());
            assertEquals(Kind.FORECAST, result.windows().get(1).source().kind());
            assertNull(result.windows().get(0).totalMm());
            assertEquals(CurrentUserContext.TOOL_REFUSAL, tool.getWeatherEvidence("OTHER-WX").error());
        }
        verify(service, times(1)).evidence(eq(1L), any(), any());
        verify(service, never()).evidence(eq(2L), any(), any());
    }
    @Test
    void receiptFailureReturnsUnavailableWithoutNumbersOrLegacyFallback() {
        when(service.evidence(anyLong(), any(), any())).thenThrow(WeatherFailure.unavailable());
        var tool = new WeatherEvidenceTool(users, zones, service);
        try (var scope = owner()) {
            var result = tool.getWeatherEvidence("TEST-WX");
            assertEquals("WEATHER_UNAVAILABLE", result.error());
            assertNull(result.receiptId());
            assertTrue(result.windows().isEmpty());
        }
    }
    @Test
    void recorderCapturesOnlyScopedReceiptIdentitiesNotPayloadOrInventedIds() {
        var recorder = new ToolInvocationRecorder("TEST-WX");
        UUID id = UUID.randomUUID();
        recorder.record("getWeatherEvidence", "{\"zoneCode\":\"TEST-WX\"}",
                "{\"zoneCode\":\"TEST-WX\",\"receiptId\":\"" + id + "\",\"receiptSha256\":\"" + "a".repeat(64) + "\"}");
        assertEquals(List.of(id), recorder.weatherReceiptIds());
        assertFalse(recorder.weatherCaptureIncomplete());
        recorder.record("getWeatherEvidence", "{\"zoneCode\":\"TEST-WX\"}",
                "{\"zoneCode\":\"OTHER-WX\",\"receiptId\":\"" + UUID.randomUUID() + "\",\"receiptSha256\":\""
                        + "a".repeat(64) + "\"}");
        assertTrue(recorder.weatherCaptureIncomplete());
        assertEquals(1, recorder.weatherReceiptIds().size());
    }
    @Test
    void existingRegistryIncludesExactlyOneNewCallbackWhenProvided() {
        var tool = new WeatherEvidenceTool(users, zones, service);
        @SuppressWarnings("unchecked")
        var provider = (ObjectProvider<WeatherEvidenceTool>) mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(tool);
        var registry = new DuriCareToolRegistry(mock(SensorDataTool.class), mock(WeatherTool.class),
                mock(KnowledgeSearchTool.class), mock(CareHistoryTool.class), mock(AlertTool.class),
                mock(ZoneProfileTool.class), mock(MoistureTrendTool.class), mock(SoilProfileTool.class), users,
                provider);
        assertSame(tool, registry.getWeatherEvidence());
        assertEquals(1, registry.getCallbacks().stream()
                .filter(c -> c.getToolDefinition().name().equals("getWeatherEvidence")).count());
    }
    ChatResponse answer(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))),
                ChatResponseMetadata.builder().model("TEST-weather-model").build());
    }
    ChatResponse call() {
        return new ChatResponse(
                List.of(new Generation(AssistantMessage.builder().content("")
                        .toolCalls(List.of(new AssistantMessage.ToolCall(UUID.randomUUID().toString(), "function",
                                "getWeatherEvidence", "{\"zoneCode\":\"TEST-WX\"}")))
                        .build())),
                ChatResponseMetadata.builder().model("TEST-weather-model").build());
    }
    @Test
    void weatherInstructionsAndReceiptSurviveGemini429FallbackWithoutRealModel() {
        var primary = mock(ChatModel.class);
        var fallback = mock(ChatModel.class);
        when(primary.getOptions()).thenReturn(GoogleGenAiChatOptions.builder().build());
        when(fallback.getOptions()).thenReturn(DeepSeekChatOptions.builder().build());
        when(service.evidence(eq(1L), any(), any())).thenReturn(receipt());
        var secured = new AuthorizedToolCallback(ToolCallbacks.from(new WeatherEvidenceTool(users, zones, service))[0],
                users);
        var g = ChatClient
                .builder(new GeminiQuotaGuard(primary, false), ObservationRegistry.NOOP, null, null,
                        ToolCallingAdvisor.builder())
                .defaultSystem(AgentSystemPrompt.TEXT).defaultToolCallbacks(secured).build();
        var d = ChatClient.builder(fallback, ObservationRegistry.NOOP, null, null, ToolCallingAdvisor.builder())
                .defaultSystem(AgentSystemPrompt.TEXT).defaultToolCallbacks(secured).build();
        when(primary.call(any(Prompt.class))).thenThrow(new ApiException(429, "RESOURCE_EXHAUSTED", "TEST quota"));
        when(fallback.call(any(Prompt.class))).thenReturn(call(),
                answer("TEST insufficient model-derived weather coverage"));
        var chat = ChatScopeTestSupport
                .allow(new AgentChatService(g, d, "TEST-gemini", "TEST-deepseek", users, null, null, "gemini"));
        chat.configureWeatherEvidence(new WeatherSettings(true, false, false, true));
        var recorder = new ToolInvocationRecorder("TEST-weather");
        try (var scope = owner()) {
            var result = chat.ask("TEST weather", List.of(), null, recorder);
            assertTrue(result.modelUsed().startsWith("deepseek/"));
        }
        assertEquals(1, recorder.weatherReceiptIds().size());
        var requests = ArgumentCaptor.forClass(Prompt.class);
        verify(fallback, times(2)).call(requests.capture());
        assertTrue(requests.getAllValues().stream().allMatch(p -> p.getInstructions().stream()
                .anyMatch(m -> m.getText() != null && m.getText().contains("WEATHER-001 EVIDENCE"))));
        var responseData = requests.getAllValues().get(1).getInstructions().stream()
                .filter(m -> m instanceof ToolResponseMessage).map(m -> (ToolResponseMessage) m)
                .flatMap(m -> m.getResponses().stream()).map(ToolResponse::responseData)
                .collect(Collectors.joining("\n"));
        assertTrue(responseData.contains("HISTORICAL_FORECAST"));
    }
    @Test
    void schedulerAdditionalWeatherToolReceiptTravelsWithAssessmentResult() {
        var primary = mock(ChatModel.class);
        when(primary.getOptions()).thenReturn(GoogleGenAiChatOptions.builder().build());
        var saved = receipt();
        when(service.evidence(eq(1L), any(), any())).thenReturn(saved);
        var secured = new AuthorizedToolCallback(ToolCallbacks.from(new WeatherEvidenceTool(users, zones, service))[0],
                users);
        var client = ChatClient.builder(primary, ObservationRegistry.NOOP, null, null, ToolCallingAdvisor.builder())
                .defaultSystem(AgentSystemPrompt.TEXT).defaultToolCallbacks(secured).build();
        when(primary.call(any(Prompt.class))).thenReturn(call(),
                answer("{\"needsAlert\":true,\"severity\":\"WARNING\",\"explanation\":\"TEST fixture evidence\"}"));
        var chat = new AgentChatService(client, client, "TEST-model", "TEST-model", users);
        chat.configureWeatherEvidence(new WeatherSettings(true, false, false, true));
        var guidance = new KnowledgeHit("TEST-WX-KB", "TEST trusted guidance", "TEST approved source", Tier.A,
                "https://example.invalid/TEST", 1, 1, 1);
        try (var scope = owner()) {
            var result = chat.assess("TEST scheduler additional weather", List.of(guidance));
            assertTrue(result.value().needsAlert());
            assertTrue(WeatherJson.json(result).contains(saved.receiptId().toString()),
                    "Every additional scheduler tool receipt must reach the save boundary");
        }
        verify(service).evidence(eq(1L), any(), any());
    }

    @Test
    void deepSeekContinuationQuotaRetainsBothWeatherAuditReceiptsOnGeminiFallback() {
        var primary = mock(ChatModel.class);
        var fallback = mock(ChatModel.class);
        when(primary.getOptions()).thenReturn(GoogleGenAiChatOptions.builder().build());
        when(fallback.getOptions()).thenReturn(DeepSeekChatOptions.builder().build());
        var first = receipt();
        var second = receipt();
        when(service.evidence(eq(1L), any(), any())).thenReturn(first, second);
        var secured = new AuthorizedToolCallback(ToolCallbacks.from(new WeatherEvidenceTool(users, zones, service))[0],
                users);
        var g = ChatClient
                .builder(new GeminiQuotaGuard(primary, false), ObservationRegistry.NOOP, null, null,
                        ToolCallingAdvisor.builder())
                .defaultSystem(AgentSystemPrompt.TEXT).defaultToolCallbacks(secured).build();
        var d = ChatClient.builder(fallback, ObservationRegistry.NOOP, null, null, ToolCallingAdvisor.builder())
                .defaultSystem(AgentSystemPrompt.TEXT).defaultToolCallbacks(secured).build();
        when(fallback.call(any(Prompt.class))).thenReturn(call())
                .thenThrow(new DeepSeekChatErrorHandler.ChatQuotaExceeded());
        when(primary.call(any(Prompt.class))).thenReturn(call(), answer("TEST stored weather coverage unavailable"));
        var chat = ChatScopeTestSupport.allow(new AgentChatService(g, d, "TEST-gemini", "TEST-deepseek", users));
        chat.configureWeatherEvidence(new WeatherSettings(true, false, false, true));
        var recorder = new ToolInvocationRecorder("TEST-weather");
        try (var scope = owner()) {
            assertTrue(chat.ask("TEST weather", List.of(), null, recorder).modelUsed().startsWith("gemini/"));
        }
        assertEquals(List.of(first.receiptId(), second.receiptId()), recorder.weatherReceiptIds());
        verify(service, times(2)).evidence(eq(1L), any(), any());
        verify(fallback, times(2)).call(any(Prompt.class));
        verify(primary, times(2)).call(any(Prompt.class));
    }
}
