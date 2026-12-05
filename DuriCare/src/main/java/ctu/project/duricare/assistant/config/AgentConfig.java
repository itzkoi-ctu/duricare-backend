package ctu.project.duricare.assistant.config;

import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.deepseek.DeepSeekChatModel;
import org.springframework.ai.deepseek.api.DeepSeekApi;
import org.springframework.ai.deepseek.api.DeepSeekApi.ChatCompletionRequest.Thinking;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.model.deepseek.autoconfigure.DeepSeekChatProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.web.client.RestClient;

import ctu.project.duricare.assistant.advisor.ChatRoundBudgetAdvisor;
import ctu.project.duricare.assistant.advisor.CurrentKnowledgeRequiredAdvisor;
import ctu.project.duricare.assistant.advisor.GovernedDispatchAdvisor;
import ctu.project.duricare.assistant.advisor.ToolAuditAdvisor;
import ctu.project.duricare.assistant.service.DeepSeekChatErrorHandler;
import ctu.project.duricare.assistant.service.GeminiQuotaGuard;

@Configuration
@EnableConfigurationProperties(DeepSeekChatProperties.class)
public class AgentConfig {
    @Bean
    public ChatClient chatClient(GoogleGenAiChatModel model, @Value("${agent.force-gemini-429:false}") boolean force429,
            DuriCareToolRegistry tools, ObjectProvider<GovernedDispatchAdvisor> governed,
            @Value("${knowledge.governed-retrieval.enabled:false}") boolean reader) {
        return configuredClient(clientBuilder(new GeminiQuotaGuard(model, force429)), tools,
                reader ? governed.getObject() : null);
    }

    @Bean
    public ChatClient deepSeekChatClient(DeepSeekChatProperties properties,
            @Value("${spring.ai.deepseek.api-key}") String apiKey, DuriCareToolRegistry tools,
            ObjectProvider<GovernedDispatchAdvisor> governed,
            @Value("${knowledge.governed-retrieval.enabled:false}") boolean reader) {
        var model = deepSeekModel(properties, deepSeekApi(apiKey, RestClient.builder()));
        return configuredClient(clientBuilder(model), tools, reader ? governed.getObject() : null);
    }

    static DeepSeekChatModel deepSeekModel(DeepSeekChatProperties properties, DeepSeekApi api) {
        var options = properties.toOptions();
        // Fail closed if external configuration attempts to enable expensive reasoning.
        if (!Thinking.DISABLED.equals(options.getThinking()) || options.getReasoningEffort() != null) {
            throw new IllegalStateException("DeepSeek requires thinking.type=disabled and reasoning-effort unset");
        }
        // Keep Google auto-configuration for scheduler/embedding; chat routing selects this client independently.
        return DeepSeekChatModel.builder().deepSeekApi(api).options(options)
                .retryTemplate(new RetryTemplate(RetryPolicy.withMaxRetries(0))).build();
    }

    static DeepSeekApi deepSeekApi(String apiKey, RestClient.Builder rest) {
        return DeepSeekApi.builder().apiKey(apiKey).restClientBuilder(rest)
                .responseErrorHandler(new DeepSeekChatErrorHandler()).build();
    }

    private ChatClient.Builder clientBuilder(ChatModel model) {
        return ChatClient.builder(model, ObservationRegistry.NOOP, null, null, ToolCallingAdvisor.builder());
    }

    private ChatClient configuredClient(ChatClient.Builder chatClientBuilder, DuriCareToolRegistry tools,
            GovernedDispatchAdvisor governed) {
        if (governed != null) {
            chatClientBuilder.defaultAdvisors(new ToolAuditAdvisor(), governed, new CurrentKnowledgeRequiredAdvisor(),
                    new ChatRoundBudgetAdvisor());
        } else {
            chatClientBuilder.defaultAdvisors(new ToolAuditAdvisor(), new CurrentKnowledgeRequiredAdvisor(),
                    new ChatRoundBudgetAdvisor());
        }
        return chatClientBuilder.defaultToolCallbacks(tools.getCallbacks()).defaultSystem(AgentSystemPrompt.TEXT)
                .build();
    }
}
