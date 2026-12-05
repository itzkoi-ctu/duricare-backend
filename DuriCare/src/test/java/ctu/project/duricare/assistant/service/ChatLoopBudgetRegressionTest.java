package ctu.project.duricare.assistant.service;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.annotation.Tool;

import ctu.project.duricare.assistant.config.AgentConfig;
import ctu.project.duricare.assistant.config.AuthorizedToolCallback;
import ctu.project.duricare.assistant.config.DuriCareToolRegistry;
import ctu.project.duricare.identity.AuthTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.calls;
import static org.mockito.Mockito.description;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Finite scripted reproduction; no network or provider credentials. */
class ChatLoopBudgetRegressionTest {
    public static class ReadTool {
        @Tool(description = "TEST query-only fixture")
        public String readTest() {
            return "TEST no additional information";
        }
    }

    @Test
    void chatCannotDispatchBeyondEightRoundsWhenGovernedReaderIsOff() {
        var model = mock(GoogleGenAiChatModel.class);
        when(model.getOptions()).thenReturn(GoogleGenAiChatOptions.builder().build());
        var users = AuthTestSupport.adminContext();
        var registry = mock(DuriCareToolRegistry.class);
        when(registry.getCallbacks())
                .thenReturn(List.of(new AuthorizedToolCallback(ToolCallbacks.from(new ReadTool())[0], users)));
        var client = new AgentConfig().chatClient(model, false, registry, null, false);
        var calls = new AtomicInteger();
        when(model.call(any(Prompt.class))).thenAnswer(i -> {
            if (calls.incrementAndGet() <= 8) {
                return new ChatResponse(List.of(new Generation(AssistantMessage.builder().content("")
                        .toolCalls(List
                                .of(new AssistantMessage.ToolCall("TEST-" + calls.get(), "function", "readTest", "{}")))
                        .build())));
            }
            return new ChatResponse(List.of(new Generation(new AssistantMessage("TEST late answer"))));
        });
        var chat = ChatScopeTestSupport.allow(
                new AgentChatService(client, client, "TEST-gemini", "TEST-deepseek", users, null, null, "gemini"));
        var answer = chat.ask("TEST repeated unsuccessful tool calls");
        assertThat(calls.get()).isLessThanOrEqualTo(8);
        assertThat(answer.value()).doesNotContain("TEST late answer");
    }
}
