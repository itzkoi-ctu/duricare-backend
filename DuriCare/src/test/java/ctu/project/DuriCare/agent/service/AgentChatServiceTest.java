package ctu.project.DuriCare.agent.service;

import com.google.genai.errors.ApiException;
import ctu.project.DuriCare.agent.controller.AgentTestController;
import ctu.project.DuriCare.agent.dto.AgentAskRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.deepseek.DeepSeekChatOptions;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.tool.annotation.Tool;

import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AgentChatServiceTest {
    private final ChatModel gemini = mock(ChatModel.class);
    private final ChatModel deepseek = mock(ChatModel.class);

    private AgentChatService service(boolean simulate, Object... tools) {
        when(gemini.getOptions()).thenReturn(GoogleGenAiChatOptions.builder().build());
        when(deepseek.getOptions()).thenReturn(DeepSeekChatOptions.builder().build());
        return ctu.project.DuriCare.agent.service.ChatScopeTestSupport.allow(new AgentChatService(
                ChatClient.builder(new GeminiQuotaGuard(gemini, simulate), ObservationRegistry.NOOP,
                        null, null, ToolCallingAdvisor.builder()).defaultTools(tools).build(),
                ChatClient.builder(deepseek, ObservationRegistry.NOOP, null, null,
                        ToolCallingAdvisor.builder()).defaultTools(tools).build(), "gemini-test", "deepseek-flash", ctu.project.DuriCare.auth.AuthTestSupport.adminContext(), null, null, "gemini"));
    }

    private ChatResponse answer(String text, String model) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))),
                ChatResponseMetadata.builder().model(model).build());
    }

    @Test
    void primarySuccessIsTaggedInControllerAndNeverCallsDeepseek() {
        when(gemini.call(any(Prompt.class))).thenReturn(answer("hello", "gemini-version"));
        var result = service(false).ask("question");
        assertThat(result.value()).isEqualTo("hello");
        assertThat(result.modelUsed()).isEqualTo("gemini/gemini-version");
        verify(deepseek, never()).call(any(Prompt.class));
    }

    @Test
    void midConversation429ReplaysExactRoleHistoryAndViewingContext() {
        when(gemini.call(any(Prompt.class))).thenThrow(new ApiException(429, "RESOURCE_EXHAUSTED", "quota"));
        when(deepseek.call(any(Prompt.class))).thenReturn(answer("zoneB reply", "deepseek-flash"));
        var history = List.<org.springframework.ai.chat.messages.Message>of(
                new org.springframework.ai.chat.messages.UserMessage("Khu zoneA có cần tưới không?"),
                new AssistantMessage("First answer for zoneA"));
        var result = service(false).ask("còn khu B thì sao?", history, "Viewing zoneB",
                new ctu.project.DuriCare.agent.conversation.ToolInvocationRecorder("TEST-fallback"));
        var primary = org.mockito.ArgumentCaptor.forClass(Prompt.class);
        var fallback = org.mockito.ArgumentCaptor.forClass(Prompt.class);
        verify(gemini).call(primary.capture());
        verify(deepseek).call(fallback.capture());
        assertThat(fallback.getValue().getInstructions()).isEqualTo(primary.getValue().getInstructions());
        assertThat(fallback.getValue().getInstructions()).filteredOn(m -> m.getMessageType() == org.springframework.ai.chat.messages.MessageType.SYSTEM)
                .hasSize(1).allSatisfy(m -> assertThat(m.getText()).contains("CITATION RULES", "Viewing zoneB"));
        assertThat(fallback.getValue().getInstructions()).filteredOn(m -> m.getMessageType() != org.springframework.ai.chat.messages.MessageType.SYSTEM)
                .extracting(org.springframework.ai.chat.messages.Message::getText)
                .containsExactly("Khu zoneA có cần tưới không?", "First answer for zoneA", "còn khu B thì sao?");
        assertThat(result.modelUsed()).isEqualTo("deepseek/deepseek-flash");
    }

    @Test
    void wrapped429ReplaysSamePromptExactlyOnceAndTagsActualModel() {
        when(gemini.call(any(Prompt.class))).thenThrow(new IllegalStateException(
                new ApiException(429, "RESOURCE_EXHAUSTED", "quota")));
        when(deepseek.call(any(Prompt.class))).thenReturn(answer("fallback", "deepseek-flash"));
        var result = service(false).ask("same question");
        assertThat(result.modelUsed()).isEqualTo("deepseek/deepseek-flash");
        var primary = org.mockito.ArgumentCaptor.forClass(Prompt.class);
        var fallback = org.mockito.ArgumentCaptor.forClass(Prompt.class);
        verify(gemini).call(primary.capture());
        verify(deepseek).call(fallback.capture());
        assertThat(fallback.getValue().getInstructions()).isEqualTo(primary.getValue().getInstructions());
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 403, 408, 500, 503})
    void otherHttpErrorsNeverFallback(int code) {
        var error = new ApiException(code, "ERROR", "429 mentioned in body is not status");
        when(gemini.call(any(Prompt.class))).thenThrow(error);
        assertThatThrownBy(() -> service(false).ask("question")).isSameAs(error);
        verify(deepseek, never()).call(any(Prompt.class));
    }

    @Test
    void timeoutNeverFallsBack() {
        var error = new IllegalStateException("timeout 429", new java.net.SocketTimeoutException());
        when(gemini.call(any(Prompt.class))).thenThrow(error);
        assertThatThrownBy(() -> service(false).ask("question")).isSameAs(error);
        verify(deepseek, never()).call(any(Prompt.class));
    }

    @Test
    void simulationSkipsGeminiAndFallbackFailureIsNotRetried() {
        var error = new ApiException(429, "RESOURCE_EXHAUSTED", "DeepSeek quota");
        when(deepseek.call(any(Prompt.class))).thenThrow(error);
        assertThatThrownBy(() -> service(true).ask("question")).isSameAs(error);
        verify(gemini, never()).call(any(Prompt.class));
        verify(deepseek).call(any(Prompt.class));
    }

    @Test
    void structuredFallbackUsesSameSchemaAndMalformedOutputDoesNotFallback() {
        when(gemini.call(any(Prompt.class))).thenThrow(new ApiException(429, "RESOURCE_EXHAUSTED", "quota"));
        when(deepseek.call(any(Prompt.class))).thenReturn(answer(
                "{\"needsAlert\":true,\"severity\":\"WARNING\",\"explanation\":\"Issue\"}", "deepseek-flash"));
        var result = service(false).assess("assess zone");
        assertThat(result.value().needsAlert()).isTrue();
        assertThat(result.modelUsed()).isEqualTo("deepseek/deepseek-flash");
        var primary = org.mockito.ArgumentCaptor.forClass(Prompt.class);
        var fallback = org.mockito.ArgumentCaptor.forClass(Prompt.class);
        verify(gemini).call(primary.capture());
        verify(deepseek).call(fallback.capture());
        assertThat(fallback.getValue().getInstructions()).isEqualTo(primary.getValue().getInstructions());

        reset(gemini, deepseek);
        when(gemini.call(any(Prompt.class))).thenReturn(answer("malformed JSON", "gemini-test"));
        assertThatThrownBy(() -> service(false).assess("assess zone")).isInstanceOf(RuntimeException.class);
        verify(deepseek, never()).call(any(Prompt.class));
    }

    public static class FailingTool {
        int calls;

        @Tool(description = "A tool whose upstream embedding service is rate limited")
        public String searchKnowledge() {
            calls++;
            throw new ApiException(429, "RESOURCE_EXHAUSTED", "embedding quota");
        }
    }

    public static class CitationTool {
        boolean empty;

        @Tool(name = "searchKnowledge", description = "Unit-test knowledge fixture, not a real source")
        public java.util.List<ctu.project.DuriCare.agent.knowledge.KnowledgeHit> searchKnowledge(org.springframework.ai.chat.model.ToolContext context) {
            var hits = empty ? java.util.List.<ctu.project.DuriCare.agent.knowledge.KnowledgeHit>of()
                    : java.util.List.of(new ctu.project.DuriCare.agent.knowledge.KnowledgeHit("synthetic", "test guidance",
                    "Synthetic unit-test source", ctu.project.DuriCare.agent.knowledge.KnowledgeEntry.Tier.A, null, .8, 1, .86));
            ((ctu.project.DuriCare.agent.knowledge.CitationEvidence) context.getContext().get(
                    ctu.project.DuriCare.agent.knowledge.CitationEvidence.CONTEXT_KEY)).record(hits);
            return hits;
        }
    }

    @Test
    void forcedFallbackCarriesReturnedSourceThroughToolContextAndRetainsCitation() {
        var call = AssistantMessage.builder().content("").toolCalls(List.of(
                new AssistantMessage.ToolCall("id", "function", "searchKnowledge", "{}"))).build();
        String advice = "Test-only advice.\nCăn cứ: Synthetic unit-test source (tầng A)";
        when(deepseek.call(any(Prompt.class))).thenReturn(new ChatResponse(List.of(new Generation(call))), answer(advice, "deepseek-flash"));
        var result = service(true, new CitationTool()).ask("question");
        assertThat(result.value()).endsWith("Căn cứ: Synthetic unit-test source (tầng A)");
        assertThat(result.modelUsed()).isEqualTo("deepseek/deepseek-flash");
        verify(gemini, never()).call(any(Prompt.class));
        verify(deepseek, times(2)).call(any(Prompt.class));
    }

    @Test
    void emptyRetrievalCannotLeakUnfoundedNumbersIntoAskOrSchedulerAdvice() {
        var call = AssistantMessage.builder().content("").toolCalls(List.of(
                new AssistantMessage.ToolCall("id", "function", "searchKnowledge", "{}"))).build();
        var tool = new CitationTool();
        tool.empty = true;
        when(gemini.call(any(Prompt.class))).thenReturn(new ChatResponse(List.of(new Generation(call))), answer("Unsupported 80% advice", "gemini-test"));
        var result = service(false, tool).ask("question");
        assertThat(result.value()).contains("chưa có căn cứ trong cơ sở tri thức").doesNotContain("80%");
        reset(gemini);
        when(gemini.call(any(Prompt.class))).thenReturn(answer(
                "{\"needsAlert\":true,\"severity\":\"WARNING\",\"explanation\":\"Unsupported 80% advice\"}", "gemini-test"));
        var assessment = service(false).assess("question", java.util.List.of());
        assertThat(assessment.value().needsAlert()).isFalse();
        assertThat(assessment.value().explanation()).contains("chưa có căn cứ").doesNotContain("80%");
    }

    @Test
    void tool429DoesNotTriggerChatFallback() {
        var message = AssistantMessage.builder().content("").toolCalls(List.of(
                new AssistantMessage.ToolCall("id", "function", "searchKnowledge", "{}"))).build();
        when(gemini.call(any(Prompt.class))).thenReturn(new ChatResponse(List.of(new Generation(message))),
                answer("Tool failed", "gemini-test"));
        var tool = new FailingTool();
        try {
            service(false, tool).ask("question");
        } catch (RuntimeException expected) {
            assertThat(expected).isNotInstanceOf(GeminiQuotaGuard.ChatQuotaExceeded.class);
        }
        assertThat(tool.calls).isEqualTo(1);
        verify(deepseek, never()).call(any(Prompt.class));
    }
}
