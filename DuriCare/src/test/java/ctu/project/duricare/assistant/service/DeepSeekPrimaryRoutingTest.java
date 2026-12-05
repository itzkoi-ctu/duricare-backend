package ctu.project.duricare.assistant.service;

import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import com.google.genai.errors.ApiException;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.deepseek.DeepSeekChatOptions;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClientResponseException;

import ctu.project.duricare.assistant.config.AgentSystemPrompt;
import ctu.project.duricare.assistant.config.AuthorizedToolCallback;
import ctu.project.duricare.assistant.tool.KnowledgeSearchTool;
import ctu.project.duricare.identity.AuthTestSupport;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.knowledge.retrieval.config.GovernedRetrievalRuntime;
import ctu.project.duricare.knowledge.retrieval.dto.CitationEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeHit;
import ctu.project.duricare.knowledge.retrieval.service.GovernedGateService;
import ctu.project.duricare.knowledge.retrieval.service.KnowledgeSearchService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.from;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.atMost;
import static org.mockito.Mockito.calls;
import static org.mockito.Mockito.description;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Offline scripted providers: routing/guard evidence, not real-model quality. */
class DeepSeekPrimaryRoutingTest {
    final ChatModel gemini = mock(ChatModel.class), deepseek = mock(ChatModel.class);
    final KnowledgeSearchService search = mock(KnowledgeSearchService.class);
    final CurrentUserContext users = AuthTestSupport.adminContext();
    ChatResponse answer(String text, String model) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))),
                ChatResponseMetadata.builder().model(model).build());
    }
    ChatResponse tool(String name) {
        return new ChatResponse(List.of(new Generation(
                AssistantMessage.builder().content("").toolCalls(List.of(new AssistantMessage.ToolCall("TEST-call",
                        "function", name, name.equals("searchKnowledge") ? "{\"query\":\"TEST\"}" : "{}"))).build())));
    }
    AgentChatService service(String provider, GovernedGateService gates, GovernedRetrievalRuntime runtime,
            Object... tools) {
        when(gemini.getOptions()).thenReturn(GoogleGenAiChatOptions.builder().build());
        when(deepseek.getOptions()).thenReturn(DeepSeekChatOptions.builder().build());
        var callbacks = Arrays.stream(ToolCallbacks.from(tools)).map(c -> new AuthorizedToolCallback(c, users))
                .toArray(ToolCallback[]::new);
        var g = ChatClient
                .builder(new GeminiQuotaGuard(gemini, false), ObservationRegistry.NOOP, null, null,
                        ToolCallingAdvisor.builder())
                .defaultSystem(AgentSystemPrompt.TEXT).defaultToolCallbacks(callbacks).build();
        var d = ChatClient.builder(deepseek, ObservationRegistry.NOOP, null, null, ToolCallingAdvisor.builder())
                .defaultSystem(AgentSystemPrompt.TEXT).defaultToolCallbacks(callbacks).build();
        return provider == null
                ? ChatScopeTestSupport.allow(new AgentChatService(g, d, "TEST-gemini", "TEST-deepseek", users))
                : ChatScopeTestSupport.allow(
                        new AgentChatService(g, d, "TEST-gemini", "TEST-deepseek", users, gates, runtime, provider));
    }
    AgentChatService service() {
        return service(null, null, null);
    }
    RestClientResponseException http(int status) {
        return new RestClientResponseException("TEST", status, "TEST", HttpHeaders.EMPTY, new byte[0],
                StandardCharsets.UTF_8);
    }
    @Test
    void defaultChatUsesDeepSeekAndActualModelTag() {
        when(deepseek.call(any(Prompt.class))).thenReturn(answer("TEST reply", "TEST-served-deepseek"));
        var result = service().ask("TEST question");
        assertThat(result.value()).isEqualTo("TEST reply");
        assertThat(result.modelUsed()).isEqualTo("deepseek/TEST-served-deepseek");
        verify(gemini, never()).call(any(Prompt.class));
    }
    @Test
    void missingModelMetadataUsesDeepSeekConfiguredName() {
        when(deepseek.call(any(Prompt.class))).thenReturn(answer("TEST reply", ""));
        assertThat(service().ask("TEST").modelUsed()).isEqualTo("deepseek/TEST-deepseek");
    }
    @Test
    void quotaFallbackReplaysHistoryIdentityAndEvidenceCollectorsExactlyOnce() {
        when(deepseek.call(any(Prompt.class))).thenThrow(new DeepSeekChatErrorHandler.ChatQuotaExceeded());
        when(gemini.call(any(Prompt.class))).thenReturn(answer("TEST fallback", "TEST-served-gemini"));
        var result = service().ask("TEST new zone",
                List.of(new UserMessage("TEST earlier"), new AssistantMessage("TEST prior answer")), "Viewing TEST-B",
                null);
        assertThat(result.modelUsed()).isEqualTo("gemini/TEST-served-gemini");
        var d = ArgumentCaptor.forClass(Prompt.class);
        var g = ArgumentCaptor.forClass(Prompt.class);
        verify(deepseek).call(d.capture());
        verify(gemini).call(g.capture());
        assertThat(g.getValue().getInstructions()).isEqualTo(d.getValue().getInstructions());
        assertThat(((ToolCallingChatOptions) g.getValue().getOptions()).getToolContext())
                .isEqualTo(((ToolCallingChatOptions) d.getValue().getOptions()).getToolContext());
    }
    @ParameterizedTest
    @ValueSource(ints = {401, 403, 500, 503})
    void nonQuotaHttpErrorsNeverInvokeGemini(int status) {
        var error = http(status);
        when(deepseek.call(any(Prompt.class))).thenThrow(error);
        assertThatThrownBy(() -> service().ask("TEST")).isSameAs(error);
        verify(gemini, never()).call(any(Prompt.class));
    }
    @Test
    void timeoutMentioning429NeverInvokesGemini() {
        var error = new IllegalStateException("TEST timeout429", new SocketTimeoutException());
        when(deepseek.call(any(Prompt.class))).thenThrow(error);
        assertThatThrownBy(() -> service().ask("TEST")).isSameAs(error);
        verify(gemini, never()).call(any(Prompt.class));
    }
    @Test
    void geminiFallback503PropagatesWithoutRetry() {
        when(deepseek.call(any(Prompt.class))).thenThrow(new DeepSeekChatErrorHandler.ChatQuotaExceeded());
        var error = http(503);
        when(gemini.call(any(Prompt.class))).thenThrow(error);
        assertThatThrownBy(() -> service().ask("TEST")).isSameAs(error);
        verify(deepseek).call(any(Prompt.class));
        verify(gemini).call(any(Prompt.class));
    }
    @Test
    void geminiFallback429CannotBounceBackToDeepSeek() {
        when(deepseek.call(any(Prompt.class))).thenThrow(new DeepSeekChatErrorHandler.ChatQuotaExceeded());
        when(gemini.call(any(Prompt.class))).thenThrow(new ApiException(429, "TEST", "TEST quota"));
        assertThatThrownBy(() -> service().ask("TEST")).isInstanceOf(GeminiQuotaGuard.ChatQuotaExceeded.class);
        verify(deepseek).call(any(Prompt.class));
        verify(gemini).call(any(Prompt.class));
    }
    @Test
    void schedulerStillUsesGeminiFirstEvenWhenChatDefaultsToDeepSeek() {
        when(gemini.call(any(Prompt.class))).thenReturn(
                answer("{\"needsAlert\":false,\"severity\":null,\"explanation\":\"TEST no alert\"}", "TEST-scheduler"));
        assertThat(service().assess("TEST").modelUsed()).isEqualTo("gemini/TEST-scheduler");
        verify(deepseek, never()).call(any(Prompt.class));
    }
    @Test
    void scheduler503NeverInvokesDeepSeek() {
        var error = http(503);
        when(gemini.call(any(Prompt.class))).thenThrow(error);
        assertThatThrownBy(() -> service().assess("TEST")).isSameAs(error);
        verify(deepseek, never()).call(any(Prompt.class));
    }
    @Test
    void explicitGeminiSelectionRemainsAvailableForRollback() {
        when(gemini.call(any(Prompt.class))).thenReturn(answer("TEST rollback", "TEST-gemini"));
        assertThat(service(" GeMiNi ", null, null).ask("TEST").modelUsed()).isEqualTo("gemini/TEST-gemini");
        verify(deepseek, never()).call(any(Prompt.class));
    }
    @ParameterizedTest
    @ValueSource(strings = {"", "unknown", "deepseek,gemini"})
    void invalidProviderFailsBeforeAnyModelCall(String provider) {
        assertThatIllegalArgumentException().isThrownBy(() -> service(provider, null, null));
        verify(deepseek, never()).call(any(Prompt.class));
        verify(gemini, never()).call(any(Prompt.class));
    }
    @Test
    void deepSeekPrimaryStillRejectsFabricatedCitation() {
        var hit = new KnowledgeHit("TEST-hit", "TEST text", "TEST approved", KnowledgeEntry.Tier.B, null, 1, 1, 1);
        when(search.search(anyString(), any(), any())).thenReturn(List.of(hit));
        when(deepseek.call(any(Prompt.class))).thenReturn(tool("searchKnowledge"),
                answer("Căn cứ: TEST approved (tầng A)", "TEST-model"));
        assertThat(service("deepseek", null, null, new KnowledgeSearchTool(search)).ask("TEST").value())
                .isEqualTo(CitationEvidence.UNVERIFIED_CITATION);
        verify(gemini, never()).call(any(Prompt.class));
    }
    @Test
    void toolHttp429DoesNotMasqueradeAsDeepSeekChatQuota() {
        when(deepseek.call(any(Prompt.class))).thenReturn(tool("readTest"), answer("TEST tool refused", "TEST-model"));
        var failed = new FailingTool();
        try {
            service("deepseek", null, null, failed).ask("TEST");
        } catch (RuntimeException expected) {
            assertThat(expected).isNotInstanceOf(DeepSeekChatErrorHandler.ChatQuotaExceeded.class);
        }
        assertThat(failed.calls).isEqualTo(1);
        verify(deepseek, atMost(2)).call(any(Prompt.class));
        verify(gemini, never()).call(any(Prompt.class));
    }
    public static class FailingTool {
        int calls;
        @Tool(description = "TEST isolated tool")
        public String readTest() {
            calls++;
            throw new RestClientResponseException("TEST-tool", 429, "TEST-tool", HttpHeaders.EMPTY, new byte[0],
                    StandardCharsets.UTF_8);
        }
    }
}
