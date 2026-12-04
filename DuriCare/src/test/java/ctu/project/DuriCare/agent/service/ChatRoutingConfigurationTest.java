package ctu.project.DuriCare.agent.service;

import ctu.project.DuriCare.auth.*;
import ctu.project.DuriCare.knowledge.governance.*;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.*;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.List;

class ChatRoutingConfigurationTest {
    ChatModel gemini = mock(ChatModel.class), deepseek = mock(ChatModel.class);
    ApplicationContextRunner context() {
        when(gemini.getOptions()).thenReturn(org.springframework.ai.google.genai.GoogleGenAiChatOptions.builder().build());
        when(deepseek.getOptions()).thenReturn(org.springframework.ai.deepseek.DeepSeekChatOptions.builder().disableThinking().build());
        return new ApplicationContextRunner().withUserConfiguration(AgentChatService.class)
                // Only satisfies the runtime bean's DependsOn ordering; no JPA/DB is started.
                .withBean("entityManagerFactory", Object.class, Object::new)
                .withBean("chatClient", ChatClient.class, () -> ChatClient.builder(gemini).build())
                .withBean("deepSeekChatClient", ChatClient.class, () -> ChatClient.builder(deepseek).build())
                .withBean(CurrentUserContext.class, AuthTestSupport::adminContext)
                .withBean(GovernedGateService.class, () -> mock(GovernedGateService.class))
                .withBean(GovernedRetrievalRuntime.class, () -> mock(GovernedRetrievalRuntime.class))
                .withPropertyValues("spring.ai.google.genai.chat.model=TEST-gemini", "spring.ai.deepseek.chat.options.model=TEST-deepseek");
    }
    ChatResponse answer() { return new ChatResponse(List.of(new Generation(new AssistantMessage("TEST reply")))); }
    ChatResponse scope() { return new ChatResponse(List.of(new Generation(new AssistantMessage("IN_SCOPE")))); }
    @Test void actualSpringConstructorDefaultsToDeepSeek() {
        when(deepseek.call(any(Prompt.class))).thenReturn(scope(), answer());
        context().run(c -> {
            assertThat(c).hasNotFailed();
            assertThat(c.getBean(AgentChatService.class).ask("TEST").modelUsed()).isEqualTo("deepseek/TEST-deepseek");
        });
        verify(gemini, never()).call(any(Prompt.class));
        verify(deepseek, times(2)).call(any(Prompt.class));
    }
    @Test void actualSpringConstructorSupportsExplicitGeminiRollback() {
        when(gemini.call(any(Prompt.class))).thenReturn(scope(), answer());
        context().withPropertyValues("agent.chat.primary-provider=gemini").run(c -> {
            assertThat(c).hasNotFailed();
            assertThat(c.getBean(AgentChatService.class).ask("TEST").modelUsed()).isEqualTo("gemini/TEST-gemini");
        });
        verify(deepseek, never()).call(any(Prompt.class));
        verify(gemini, times(2)).call(any(Prompt.class));
    }
    @Test void unknownSettingPreventsServiceStartup() {
        context().withPropertyValues("agent.chat.primary-provider=typo").run(c -> {
            assertThat(c).hasFailed();
            assertThat(c.getStartupFailure()).hasRootCauseMessage("AGENT_CHAT_PRIMARY_PROVIDER must be deepseek or gemini");
        });
        verify(gemini, never()).call(any(Prompt.class));verify(deepseek, never()).call(any(Prompt.class));
    }
}
