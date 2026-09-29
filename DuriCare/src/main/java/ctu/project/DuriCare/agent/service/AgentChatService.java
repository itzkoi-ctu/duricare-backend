package ctu.project.DuriCare.agent.service;

import ctu.project.DuriCare.agent.dto.AgenticAssessment;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ResponseEntity;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.function.Function;

@Service
@Slf4j
public class AgentChatService {
    private final ChatClient gemini;
    private final ChatClient deepseek;
    private final String geminiModel;
    private final String deepseekModel;

    public AgentChatService(@Qualifier("chatClient") ChatClient gemini,
            @Qualifier("deepSeekChatClient") ChatClient deepseek,
            @Value("${spring.ai.google.genai.chat.model}") String geminiModel,
            @Value("${spring.ai.deepseek.chat.options.model}") String deepseekModel) {
        this.gemini = gemini;
        this.deepseek = deepseek;
        this.geminiModel = geminiModel;
        this.deepseekModel = deepseekModel;
    }

    public record Result<T>(T value, String modelUsed) {}

    public Result<String> ask(String question) {
        return execute(client -> {
            ChatResponse response = client.prompt().user(question).call().chatResponse();
            return new ResponseEntity<>(response, response.getResult().getOutput().getText());
        });
    }

    public Result<AgenticAssessment> assess(String prompt) {
        return execute(client -> client.prompt().user(prompt).call().responseEntity(AgenticAssessment.class));
    }

    private <T> Result<T> execute(Function<ChatClient, ResponseEntity<ChatResponse, T>> request) {
        try {
            return answered(request.apply(gemini), "gemini", geminiModel);
        } catch (GeminiQuotaGuard.ChatQuotaExceeded quota) {
            log.warn("Agent Gemini chat HTTP 429; retrying same request once via DeepSeek");
        }
        // Outside the catch: a failed fallback is propagated, never retried here.
        return answered(request.apply(deepseek), "deepseek", deepseekModel);
    }

    private <T> Result<T> answered(ResponseEntity<ChatResponse, T> response, String provider, String configuredModel) {
        String model = response.response().getMetadata().getModel();
        String modelUsed = provider + "/" + (model == null || model.isBlank() ? configuredModel : model);
        log.info("Agent response completed modelUsed={}", modelUsed);
        return new Result<>(response.entity(), modelUsed);
    }
}
