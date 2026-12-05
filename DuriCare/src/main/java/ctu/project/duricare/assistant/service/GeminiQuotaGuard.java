package ctu.project.duricare.assistant.service;

import java.util.Collections;
import java.util.IdentityHashMap;

import com.google.genai.errors.ApiException;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.web.client.RestClientResponseException;

/**
 * Marks only chat transport 429s, outside the advisor's tool execution loop.
 */
public final class GeminiQuotaGuard implements ChatModel {
    private final ChatModel delegate;
    private final boolean force429;

    public GeminiQuotaGuard(ChatModel delegate, boolean force429) {
        this.delegate = delegate;
        this.force429 = force429;
    }

    @Override
    public ChatOptions getOptions() {
        return delegate.getOptions();
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        if (force429) {
            throw new ChatQuotaExceeded(new ApiException(429, "RESOURCE_EXHAUSTED", "Simulated Gemini chat 429"));
        }
        try {
            return delegate.call(prompt);
        } catch (RuntimeException error) {
            var visited = Collections.newSetFromMap(new IdentityHashMap<Throwable, Boolean>());
            for (Throwable cause = error; cause != null && visited.add(cause); cause = cause.getCause()) {
                if ((cause instanceof ApiException api && api.code() == 429)
                        || (cause instanceof RestClientResponseException http && http.getStatusCode().value() == 429)) {
                    throw new ChatQuotaExceeded(error);
                }
            }
            throw error;
        }
    }

    public static final class ChatQuotaExceeded extends RuntimeException {
        public ChatQuotaExceeded(Throwable cause) {
            super("Gemini chat HTTP 429", cause);
        }
    }
}
