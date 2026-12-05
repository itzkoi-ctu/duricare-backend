package ctu.project.duricare.assistant.service;

import java.io.IOException;
import java.net.URI;

import org.springframework.ai.retry.RetryUtils;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.web.client.ResponseErrorHandler;

/** Marks a quota response at the DeepSeek chat HTTP boundary, never by error text. */
public final class DeepSeekChatErrorHandler implements ResponseErrorHandler {
    @Override
    public boolean hasError(ClientHttpResponse response) throws IOException {
        return RetryUtils.DEFAULT_RESPONSE_ERROR_HANDLER.hasError(response);
    }

    @Override
    public void handleError(URI url, HttpMethod method, ClientHttpResponse response) throws IOException {
        if (response.getStatusCode().value() == 429) {
            throw new ChatQuotaExceeded();
        }
        RetryUtils.DEFAULT_RESPONSE_ERROR_HANDLER.handleError(url, method, response);
    }

    public static final class ChatQuotaExceeded extends RuntimeException {
        public ChatQuotaExceeded() {
            super("DeepSeek chat HTTP 429");
        }
    }
}
