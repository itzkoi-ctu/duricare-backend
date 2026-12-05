package ctu.project.duricare.assistant.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.google.genai.errors.ApiException;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.deepseek.DeepSeekChatOptions;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.annotation.Tool;

import ctu.project.duricare.assistant.advisor.ChatRoundBudgetAdvisor;
import ctu.project.duricare.assistant.advisor.GovernedDispatchAdvisor;
import ctu.project.duricare.assistant.config.AuthorizedToolCallback;
import ctu.project.duricare.identity.AuthTestSupport;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.knowledge.retrieval.config.GovernedRetrievalRuntime;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.service.GovernedGateService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.from;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.calls;
import static org.mockito.Mockito.description;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Application advisor/tool loop with scripted models; no HTTP/DB/provider calls. */
class ChatRoundBudgetIntegrationTest {
    ChatModel gemini = mock(ChatModel.class), deepseek = mock(ChatModel.class);
    final CurrentUserContext users = AuthTestSupport.adminContext();
    public static class ReadTool {
        @Tool(description = "TEST query fixture")
        public String readTest() {
            return "TEST data unchanged";
        }
    }
    ChatResponse answer(String value) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(value))));
    }
    ChatResponse tool() {
        return new ChatResponse(List.of(new Generation(AssistantMessage.builder().content("")
                .toolCalls(List
                        .of(new AssistantMessage.ToolCall(UUID.randomUUID().toString(), "function", "readTest", "{}")))
                .build())));
    }
    ChatClient client(ChatModel model, GovernedRetrievalRuntime runtime, GovernedGateService gates) {
        var callback = new AuthorizedToolCallback(ToolCallbacks.from(new ReadTool())[0], users);
        var builder = ChatClient.builder(model, ObservationRegistry.NOOP, null, null, ToolCallingAdvisor.builder())
                .defaultToolCallbacks(callback).defaultAdvisors(new ChatRoundBudgetAdvisor());
        if (runtime != null) {
            builder.defaultAdvisors(new GovernedDispatchAdvisor(runtime, gates));
        }
        return builder.build();
    }
    AgentChatService service(String provider, GovernedRetrievalRuntime runtime, GovernedGateService gates) {
        when(gemini.getOptions()).thenReturn(GoogleGenAiChatOptions.builder().build());
        when(deepseek.getOptions()).thenReturn(DeepSeekChatOptions.builder().build());
        return ChatScopeTestSupport.allow(new AgentChatService(
                client(new GeminiQuotaGuard(gemini, false), runtime, gates), client(deepseek, runtime, gates),
                "TEST-gemini", "TEST-deepseek", users, gates, runtime, provider));
    }
    @ParameterizedTest
    @ValueSource(strings = {"gemini", "deepseek"})
    void quotaFallbackSharesEightRoundsRatherThanStartingAnotherBudget(String provider) {
        var first = provider.equals("gemini") ? gemini : deepseek;
        var second = provider.equals("gemini") ? deepseek : gemini;
        var n = new AtomicInteger();
        when(first.call(any(Prompt.class))).thenAnswer(i -> {
            if (n.incrementAndGet() <= 4) {
                return tool();
            }
            if (provider.equals("gemini")) {
                throw new ApiException(429, "TEST", "TEST quota");
            }
            throw new DeepSeekChatErrorHandler.ChatQuotaExceeded();
        });
        when(second.call(any(Prompt.class))).thenReturn(tool());
        var result = service(provider, null, null).ask("TEST repeat query");
        assertThat(result.value()).isEqualTo(ChatRoundBudget.REFUSAL);
        assertThat(result.modelUsed()).isEqualTo("chat-guard");
        verify(first, times(5)).call(any(Prompt.class));
        verify(second, times(3)).call(any(Prompt.class));
    }
    @Test
    void finalAnswerOnEighthRoundIsStillAccepted() {
        var calls = new AtomicInteger();
        when(deepseek.call(any(Prompt.class)))
                .thenAnswer(i -> calls.incrementAndGet() < 8 ? tool() : answer("TEST complete answer"));
        var result = service("deepseek", null, null).ask("TEST bounded query");
        assertThat(result.value()).isEqualTo("TEST complete answer");
        assertThat(result.modelUsed()).isEqualTo("deepseek/TEST-deepseek");
        assertThat(calls.get()).isEqualTo(8);
    }
    @Test
    void nextQuestionHasFreshBudgetAfterPreviousExhaustion() {
        when(deepseek.call(any(Prompt.class))).thenReturn(tool());
        var service = service("deepseek", null, null);
        assertThat(service.ask("TEST first").value()).isEqualTo(ChatRoundBudget.REFUSAL);
        when(deepseek.call(any(Prompt.class))).thenReturn(answer("TEST next answer"));
        assertThat(service.ask("TEST second").value()).isEqualTo("TEST next answer");
        verify(deepseek, times(9)).call(any(Prompt.class));
    }
    @Test
    void shorterGovernedRoundLimitRetainsItsExistingRefusal() {
        var runtime = mock(GovernedRetrievalRuntime.class);
        var gates = mock(GovernedGateService.class);
        when(runtime.enabled()).thenReturn(true);
        when(runtime.maxModelRounds()).thenReturn(2);
        when(deepseek.call(any(Prompt.class))).thenReturn(tool());
        var result = service("deepseek", runtime, gates).ask("TEST governed bound");
        assertThat(result.value()).isEqualTo(GovernedEvidence.REFUSAL);
        assertThat(result.evidence().rejected()).isTrue();
        verify(deepseek, times(2)).call(any(Prompt.class));
        verify(gemini, never()).call(any(Prompt.class));
        verify(gates, never()).admitAnswer(any(), anyString());
    }
    @Test
    void legacySchedulerIsUnaffectedByChatOnlyBudget() {
        var calls = new AtomicInteger();
        when(gemini.call(any(Prompt.class))).thenAnswer(i -> calls.incrementAndGet() < 9
                ? tool()
                : answer("{\"needsAlert\":false,\"severity\":null,\"explanation\":\"TEST no alert\"}"));
        var result = service("deepseek", null, null).assess("TEST scheduler");
        assertThat(result.value().needsAlert()).isFalse();
        assertThat(calls.get()).isEqualTo(9);
        verify(deepseek, never()).call(any(Prompt.class));
    }
    @ParameterizedTest
    @ValueSource(strings = {"missing", "forged"})
    void askPathWithoutTrustedBudgetCannotReachModel(String context) {
        when(deepseek.getOptions()).thenReturn(DeepSeekChatOptions.builder().build());
        var client = client(deepseek, null, null);
        Map<String, Object> values = context.equals("missing")
                ? Map.of()
                : Map.of(ChatRoundBudget.CONTEXT_KEY, "model-controlled text");
        assertThatThrownBy(() -> client.prompt().advisors(a -> a.param("duricare.path", "ask")).toolContext(values)
                .user("TEST").call().content()).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CHAT_BUDGET_CONTEXT_MISSING");
        verify(deepseek, never()).call(any(Prompt.class));
    }
}
