package ctu.project.duricare.knowledge.importing.ai.client;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.deepseek.DeepSeekChatModel;
import org.springframework.ai.deepseek.DeepSeekChatOptions;
import org.springframework.ai.deepseek.api.DeepSeekApi;
import org.springframework.ai.deepseek.api.ResponseFormat;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionResult;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import ctu.project.duricare.knowledge.importing.ai.exception.AiFailure;
import ctu.project.duricare.knowledge.importing.ai.service.AiPolicy;

/** One isolated SDK call per reserved attempt. No tools, advisors, streaming or fallback. */
public final class AiProvider implements AutoCloseable {
    public record Reply(String disposition, String content, String finish, String returnedModel, Integer inputTokens,
            Integer outputTokens, int retryAfterSeconds) {
    }
    private static final class Status extends RuntimeException {
        final int status, retry;
        Status(int status, int retry) {
            super("provider_status");
            this.status = status;
            this.retry = retry;
        }
    }
    private final DeepSeekChatModel model;
    private final ExecutorService calls = Executors.newSingleThreadExecutor(r -> {
        var t = new Thread(r, "knowledge-import-ai-http");
        t.setDaemon(true);
        return t;
    });
    private final Duration wall;
    public AiProvider(String key) {
        this(key, "https://api.deepseek.com", Duration.ofSeconds(60));
    }
    /** Package-private loopback constructor for actual-wire tests, never exposed as runtime endpoint config. */
    AiProvider(String key, String base, Duration wall) {
        if (key == null || key.isBlank()) {
            throw new AiFailure(503, "ai_provider_unavailable");
        }
        URI uri = URI.create(base);
        if (!"https://api.deepseek.com".equals(base) && !(uri.getHost() != null
                && Set.of("127.0.0.1", "localhost").contains(uri.getHost()) && "http".equals(uri.getScheme()))) {
            throw new AiFailure(503, "ai_provider_unavailable");
        }
        this.wall = wall;
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER).version(HttpClient.Version.HTTP_1_1).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(wall);
        var rest = RestClient.builder().requestFactory(factory).requestInterceptor((request, body, execution) -> {
            ClientHttpResponse response = execution.execute(request, body);
            try (response) {
                byte[] bytes = response.getBody().readNBytes(262145);
                if (bytes.length > 262144) {
                    throw new Status(0, 0);
                }
                int status = response.getStatusCode().value();
                if (status != 200) {
                    int retry = 0;
                    String header = response.getHeaders().getFirst("Retry-After");
                    if (header != null && header.matches("[0-9]{1,3}")) {
                        retry = Integer.parseInt(header);
                    }
                    throw new Status(status, retry);
                }
                var headers = new HttpHeaders();
                headers.putAll(response.getHeaders());
                var code = response.getStatusCode();
                return new ClientHttpResponse() {
                    public HttpStatusCode getStatusCode() {
                        return code;
                    }
                    public String getStatusText() {
                        return "OK";
                    }
                    public HttpHeaders getHeaders() {
                        return headers;
                    }
                    public InputStream getBody() {
                        return new ByteArrayInputStream(bytes);
                    }
                    public void close() {
                    }
                };
            }
        });
        var options = DeepSeekChatOptions.builder().model(AiPolicy.MODEL).temperature(0.0).maxTokens(4096)
                .disableThinking().tools(List.of()).toolChoice("none")
                .responseFormat(ResponseFormat.builder().type(ResponseFormat.Type.JSON_OBJECT).build()).build();
        var api = DeepSeekApi.builder().apiKey(key).baseUrl(base).restClientBuilder(rest).build();
        var denyTools = new ToolCallingManager() {
            public List<ToolDefinition> resolveToolDefinitions(ToolCallingChatOptions ignored) {
                return List.of();
            }
            public ToolExecutionResult executeToolCalls(Prompt ignored, ChatResponse response) {
                throw new AiFailure(400, "invalid_output");
            }
        };
        model = DeepSeekChatModel.builder().deepSeekApi(api).options(options).toolCallingManager(denyTools)
                .retryTemplate(new RetryTemplate(RetryPolicy.withMaxRetries(0)))
                .observationRegistry(ObservationRegistry.NOOP).build();
    }
    public Reply call(String envelope, boolean repair, AtomicBoolean cancel) {
        var messages = AiPolicy.messages(envelope, repair);
        if (cancel.get()) {
            return unknown();
        }
        Future<Reply> future = calls.submit(() -> {
            var response = model.call(new Prompt(List.of(new SystemMessage(messages.get(0).get("content")),
                    new UserMessage(messages.get(1).get("content")))));
            if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
                return new Reply("INVALID", null, null, null, null, null, 0);
            }
            var result = response.getResult();
            var metadata = response.getMetadata();
            var usage = metadata.getUsage();
            if (!result.getOutput().getToolCalls().isEmpty()) {
                return new Reply("INVALID", null, "tool_calls", metadata.getModel(), null, null, 0);
            }
            String finish = result.getMetadata().getFinishReason();
            // SDK 2.0.1 normalizes provider enum values to uppercase. Wire semantics remain lowercase.
            return new Reply("OK", result.getOutput().getText(),
                    finish == null ? null : finish.toLowerCase(Locale.ROOT), metadata.getModel(),
                    usage == null || usage.getTotalTokens() == null || usage.getTotalTokens() == 0
                            ? null
                            : usage.getPromptTokens(),
                    usage == null || usage.getTotalTokens() == null || usage.getTotalTokens() == 0
                            ? null
                            : usage.getCompletionTokens(),
                    0);
        });
        long deadline = System.nanoTime() + wall.toNanos();
        try {
            for (;;) {
                if (cancel.get()) {
                    future.cancel(true);
                    return unknown();
                }
                long left = deadline - System.nanoTime();
                if (left <= 0) {
                    future.cancel(true);
                    return unknown();
                }
                try {
                    return future.get(Math.min(left, TimeUnit.MILLISECONDS.toNanos(100)), TimeUnit.NANOSECONDS);
                } catch (TimeoutException waiting) {
                    /* bounded wait checks cancellation and total header/body deadline */}
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            future.cancel(true);
            return unknown();
        } catch (ExecutionException failed) {
            for (Throwable e = failed.getCause(); e != null; e = e.getCause()) {
                if (e instanceof Status s) {
                    if (s.status == 429 && s.retry <= 30) {
                        return new Reply("RETRY", null, null, null, null, null, s.retry);
                    }
                    if (s.status >= 400 && s.status < 500) {
                        return new Reply("FATAL", null, null, null, null, null, 0);
                    }
                    return unknown();
                }
            }
            // SDK parse errors may follow an uncertain body/transport failure: never resend blindly.
            return unknown();
        }
    }
    private static Reply unknown() {
        return new Reply("UNKNOWN", null, null, null, null, null, 0);
    }
    @Override
    public void close() {
        calls.shutdownNow();
    }
}
