package ctu.project.duricare.assistant.tool;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.support.ToolCallbacks;

import ctu.project.duricare.assistant.config.AuthorizedToolCallback;
import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.assistant.service.ChatScopeTestSupport;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.farm.service.FarmZoneScopeLookupAdapter;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.weather.dto.WeatherRequests;
import ctu.project.duricare.weather.service.IWeatherHistoryService;
import ctu.project.duricare.weather.service.WeatherAggregator;
import ctu.project.duricare.weather.service.WeatherJson;
import ctu.project.duricare.weather.service.WeatherPlanner;

import static ctu.project.duricare.weather.dto.WeatherTypes.Dataset;
import static ctu.project.duricare.weather.dto.WeatherTypes.Kind;
import static ctu.project.duricare.weather.dto.WeatherTypes.Location;
import static ctu.project.duricare.weather.dto.WeatherTypes.StoredValue;
import static ctu.project.duricare.weather.dto.WeatherTypes.Summary;
import static ctu.project.duricare.weather.dto.WeatherTypes.Variable;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Scripted provider: proves the real tool transports Java evidence, not model compliance. */
class WeatherChatBoundaryTest {
    @ParameterizedTest
    @ValueSource(strings = {"AVAILABLE", "PARTIAL", "STALE", "UNAVAILABLE"})
    void preservesWindowsCoverageNullTotalsAndModelProvenanceAtModelBoundary(String status) {
        var zones = mock(ZoneRepository.class);
        var users = new CurrentUserContext(new FarmZoneScopeLookupAdapter(zones));
        var store = mock(IWeatherHistoryService.class);
        var model = mock(ChatModel.class);
        when(zones.findFarmIdByCode("TEST-WX-CHAT")).thenReturn(Optional.of(4L));
        when(model.getOptions()).thenReturn(GoogleGenAiChatOptions.builder().build());
        Instant now = Instant.parse("2026-11-22T07:27:00Z");
        var location = new Location(UUID.randomUUID(), 4, 1, 10, 105, true);
        var past = WeatherPlanner.summary("PAST", 24, null, now);
        var future = WeatherPlanner.summary("FUTURE", 48, null, now);
        var summaries = new ArrayList<Summary>();
        for (var kind : List.of(Kind.HISTORICAL_FORECAST, Kind.FORECAST)) {
            var window = kind == Kind.FORECAST ? future : past;
            int hours = kind == Kind.FORECAST ? 48 : 24;
            var capture = UUID.randomUUID();
            var values = new ArrayList<StoredValue>();
            for (int i = 0; i < (status.equals("PARTIAL") ? hours - 1 : hours); i++) {
                Instant start = window.from().plusSeconds(i * 3600L);
                BigDecimal amount = status.equals("UNAVAILABLE") ? null : new BigDecimal("0.1");
                values.add(new StoredValue(UUID.randomUUID(), capture, 4, 1, kind, Dataset.OPEN_METEO_FORECAST_V1,
                        Variable.precipitation, "mm", start, start.plusSeconds(3600), "PRECEDING_HOUR", amount,
                        amount == null ? "MISSING" : "PRESENT", status.equals("STALE") ? now.minusSeconds(21601) : now,
                        null, "a".repeat(64)));
            }
            summaries.add(WeatherAggregator.summarize(location, true, kind, window, now, now, values));
        }
        var receipt = new WeatherRequests.EvidenceReceipt(UUID.randomUUID(), now, 4, 1, "a".repeat(64), now, summaries,
                List.of(), "WX-SUM-1", "b".repeat(64));
        when(store.evidence(eq(4L), any(), any())).thenReturn(receipt);
        var callback = new AuthorizedToolCallback(ToolCallbacks.from(new WeatherEvidenceTool(users, zones, store))[0],
                users);
        var client = ChatClient.builder(model, ObservationRegistry.NOOP, null, null, ToolCallingAdvisor.builder())
                .defaultToolCallbacks(callback).build();
        var call = AssistantMessage.builder().content("").toolCalls(List.of(new AssistantMessage.ToolCall("TEST-call",
                "function", "getWeatherEvidence", "{\"zoneCode\":\"TEST-WX-CHAT\"}"))).build();
        when(model.call(any(Prompt.class))).thenReturn(new ChatResponse(List.of(new Generation(call))),
                new ChatResponse(List.of(new Generation(new AssistantMessage("TEST scripted acknowledgement")))));
        var chat = ChatScopeTestSupport
                .allow(new AgentChatService(client, client, "TEST-primary", "TEST-fallback", users));
        try (var scope = users
                .withIdentity(new CurrentUserContext.Identity("TEST-owner@chat.invalid", Role.OWNER, 4L, false))) {
            chat.ask("TEST weather evidence");
        }
        var requests = ArgumentCaptor.forClass(WeatherRequests.EvidenceRequest.class);
        verify(store).evidence(eq(4L), any(), requests.capture());
        assertThat(requests.getValue().windows()).extracting(WeatherRequests.SummaryRequest::hours).containsExactly(24,
                48);
        assertThat(requests.getValue().windows()).extracting(WeatherRequests.SummaryRequest::direction)
                .containsExactly("PAST", "FUTURE");
        var prompts = ArgumentCaptor.forClass(Prompt.class);
        verify(model, times(2)).call(prompts.capture());
        String payload = prompts.getAllValues().get(1).getInstructions().stream()
                .filter(ToolResponseMessage.class::isInstance).map(ToolResponseMessage.class::cast)
                .flatMap(m -> m.getResponses().stream()).map(ToolResponseMessage.ToolResponse::responseData).findFirst()
                .orElseThrow();
        assertThat(payload).contains(WeatherJson.json(summaries.get(0)), WeatherJson.json(summaries.get(1)),
                receipt.receiptId().toString());
        assertThat(summaries).extracting(Summary::status).containsOnly(status);
        assertThat(summaries).extracting(s -> s.source().dataBasis())
                .containsOnly("MODEL_DERIVED_NOT_STATION_OBSERVATION");
        assertThat(summaries).extracting(s -> s.source().kind()).containsExactly(Kind.HISTORICAL_FORECAST,
                Kind.FORECAST);
        if (!status.equals("AVAILABLE")) {
            assertThat(summaries).extracting(Summary::totalMm).containsOnlyNulls();
        } else {
            assertThat(summaries).extracting(Summary::totalMm).containsExactly(new BigDecimal("2.4"),
                    new BigDecimal("4.8"));
        }
    }
}
