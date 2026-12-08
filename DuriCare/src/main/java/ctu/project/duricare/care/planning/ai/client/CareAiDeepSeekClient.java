package ctu.project.duricare.care.planning.ai.client;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

import tools.jackson.databind.JsonNode;

import ctu.project.duricare.care.planning.ai.service.CareAiOutputDiagnostic;
import ctu.project.duricare.care.planning.ai.service.CareAiOutputDiagnostic.Field;
import ctu.project.duricare.care.planning.ai.service.CareAiOutputDiagnostic.Reason;
import ctu.project.duricare.care.planning.ai.service.CareAiPrompt;
import ctu.project.duricare.care.planning.service.CareCommandCodec;
import ctu.project.duricare.care.planning.service.CarePlanDocuments;

/** One bounded HTTP dispatch, no redirects/tools/repair/fallback/retry. Credentials never enter saved input. */
public final class CareAiDeepSeekClient implements CareAiModelClient {
    private final HttpClient http;
    private final URI endpoint;
    private final String key;
    private final String model;
    private final Duration timeout;

    public CareAiDeepSeekClient(String key, String model) {
        this(key, model, URI.create("https://api.deepseek.com/chat/completions"), Duration.ofSeconds(60));
    }

    CareAiDeepSeekClient(String key, String model, URI endpoint, Duration timeout) {
        if (!"https://api.deepseek.com/chat/completions".equals(endpoint.toString())
                && !("http".equals(endpoint.getScheme())
                        && Set.of("localhost", "127.0.0.1").contains(endpoint.getHost())
                        && endpoint.getUserInfo() == null)) {
            throw new IllegalArgumentException("Unapproved model endpoint");
        }
        this.key = key;
        this.model = model;
        this.endpoint = endpoint;
        this.timeout = timeout;
        http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).followRedirects(HttpClient.Redirect.NEVER)
                .version(HttpClient.Version.HTTP_1_1).build();
    }

    @Override
    public Reply generate(String envelope, AtomicBoolean cancelled) {
        if (key == null || key.isBlank() || model == null || model.isBlank() || cancelled.get()) {
            return new Reply("UNKNOWN", null, null, null, null);
        }
        String system;
        try {
            if (envelope == null || envelope.getBytes(StandardCharsets.UTF_8).length > 49152) {
                return invalid(Reason.DOMAIN_VALIDATION);
            }
            system = CareAiPrompt.system(CareCommandCodec.JSON.readTree(envelope));
        } catch (RuntimeException invalidContext) {
            return invalid(Reason.DOMAIN_VALIDATION);
        }
        var body = CarePlanDocuments.object().put("model", model).put("temperature", 0).put("max_tokens", 4096)
                .put("stream", false);
        body.set("thinking", CarePlanDocuments.object().put("type", "disabled"));
        body.set("response_format", CarePlanDocuments.object().put("type", "json_object"));
        body.set("messages",
                CareCommandCodec.JSON.createArrayNode()
                        .add(CarePlanDocuments.object().put("role", "system").put("content", system))
                        .add(CarePlanDocuments.object().put("role", "user").put("content", envelope)));
        var request = HttpRequest.newBuilder(endpoint).timeout(timeout).header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + key)
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8)).build();
        var future = http.sendAsync(request, info -> new LimitedBody(262144));
        long deadline = System.nanoTime() + timeout.toNanos();
        try {
            HttpResponse<byte[]> response;
            for (;;) {
                if (cancelled.get() || System.nanoTime() >= deadline) {
                    future.cancel(true);
                    return new Reply("UNKNOWN", null, null, null, null);
                }
                try {
                    response = future.get(
                            Math.min(100, Math.max(1, TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime()))),
                            TimeUnit.MILLISECONDS);
                    break;
                } catch (TimeoutException waiting) {
                    // Cancellation and absolute body deadline are checked between bounded waits.
                }
            }
            if (response.statusCode() != 200) {
                return new Reply("FAILED", null, null, null, null);
            }
            var value = CareCommandCodec.JSON.readTree(response.body());
            var choices = value.get("choices");
            if (choices == null || !choices.isArray() || choices.size() != 1) {
                return invalid(Reason.PROVIDER_CHOICES);
            }
            if (!"stop".equals(choices.get(0).path("finish_reason").asString())) {
                return invalid(Reason.PROVIDER_FINISH);
            }
            if (!model.equals(value.path("model").asString())) {
                return invalid(Reason.PROVIDER_MODEL);
            }
            var message = choices.get(0).path("message");
            if (message.hasNonNull("tool_calls") || !message.path("content").isString()) {
                return invalid(Reason.PROVIDER_MESSAGE);
            }
            if (message.get("content").asString().getBytes(StandardCharsets.UTF_8).length > 65536) {
                return invalid(Reason.PROVIDER_CONTENT_SIZE);
            }
            return new Reply("RETURNED", message.get("content").asString(), model,
                    usage(value.path("usage").get("prompt_tokens")),
                    usage(value.path("usage").get("completion_tokens")));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            future.cancel(true);
            return new Reply("UNKNOWN", null, null, null, null);
        } catch (Exception unavailable) {
            future.cancel(true);
            return new Reply("UNKNOWN", null, null, null, null,
                    new CareAiOutputDiagnostic(Reason.PROVIDER_RESPONSE_UNREADABLE, Field.PROVIDER_ENVELOPE, -1));
        }
    }

    private Reply invalid(Reason reason) {
        return new Reply("INVALID", null, model, null, null,
                new CareAiOutputDiagnostic(reason, Field.PROVIDER_ENVELOPE, -1));
    }

    private Long usage(JsonNode value) {
        if (value == null || !value.isIntegralNumber()) {
            return null;
        }
        long result = value.asLong(-1);
        return result < 0 ? null : result;
    }

    private static final class LimitedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> delegate = HttpResponse.BodySubscribers.ofByteArray();
        private final int limit;
        private Flow.Subscription subscription;
        private long bytes;
        private boolean stopped;

        private LimitedBody(int limit) {
            this.limit = limit;
        }

        @Override
        public CompletionStage<byte[]> getBody() {
            return delegate.getBody();
        }

        @Override
        public void onSubscribe(Flow.Subscription value) {
            subscription = value;
            delegate.onSubscribe(value);
        }

        @Override
        public void onNext(List<ByteBuffer> buffers) {
            if (stopped) {
                return;
            }
            bytes += buffers.stream().mapToLong(ByteBuffer::remaining).sum();
            if (bytes > limit) {
                stopped = true;
                subscription.cancel();
                delegate.onError(new IllegalStateException("Provider response size exceeded"));
            } else {
                delegate.onNext(buffers);
            }
        }

        @Override
        public void onError(Throwable failure) {
            if (!stopped) {
                stopped = true;
                delegate.onError(failure);
            }
        }

        @Override
        public void onComplete() {
            if (!stopped) {
                stopped = true;
                delegate.onComplete();
            }
        }
    }
}
