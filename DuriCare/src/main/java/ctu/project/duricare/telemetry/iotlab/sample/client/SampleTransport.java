package ctu.project.duricare.telemetry.iotlab.sample.client;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import java.util.function.Supplier;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;

import ctu.project.duricare.telemetry.iotlab.client.IotLabClient;
import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;
import ctu.project.duricare.telemetry.iotlab.dto.IotLabTimeWindow;
import ctu.project.duricare.telemetry.iotlab.sample.exception.SampleFailure;
import ctu.project.duricare.telemetry.iotlab.sample.service.SampleCodec;

/** Isolated token per run, no redirects, one page, bounded physical sends and streaming body. */
@Component
public class SampleTransport {
    private final IotLabProperties properties;
    private final HttpClient http;
    private final boolean localDouble;
    private final SampleTransportPolicy policy;
    @Autowired
    public SampleTransport(IotLabProperties p, SampleTransportPolicy policy) {
        this(p, false, policy);
    }
    public SampleTransport(IotLabProperties p) {
        this(p, false, new SampleTransportPolicy(false, ""));
    }
    // Package-private local-double seam; production uses the reviewed, default-deny server policy.
    SampleTransport(IotLabProperties p, boolean localDouble) {
        this(p, localDouble, new SampleTransportPolicy(false, ""));
    }
    private SampleTransport(IotLabProperties p, boolean localDouble, SampleTransportPolicy policy) {
        this.properties = p;
        this.localDouble = localDouble;
        this.policy = policy;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER).build();
    }
    public void preflight() {
        try {
            properties.validateForUse();
        } catch (RuntimeException e) {
            throw new SampleFailure(503, "ITS_RUNTIME_NOT_READY");
        }
        if (!localDouble) {
            policy.validate(properties);
        }
    }
    static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
    URI endpoint(String s) {
        URI u;
        try {
            u = URI.create(s);
        } catch (RuntimeException e) {
            throw new SampleFailure(503, "ITS_RUNTIME_NOT_READY");
        }
        if (u.getHost() == null || u.getUserInfo() != null || u.getFragment() != null) {
            throw new SampleFailure(503, "ITS_RUNTIME_NOT_READY");
        }
        boolean loop = localDouble && "http".equals(u.getScheme())
                && Set.of("127.0.0.1", "localhost", "[::1]").contains(u.getHost());
        boolean pinned = !localDouble && "http".equals(u.getScheme()) && policy.permitsHttp(u, properties);
        if ((!"https".equals(u.getScheme()) && !loop && !pinned) || u.getHost() == null || u.getUserInfo() != null
                || u.getFragment() != null) {
            throw new SampleFailure(503, "ITS_RUNTIME_NOT_READY");
        }
        return u;
    }
    private HttpResponse<byte[]> send(URI uri, String body, String bearer, Supplier<Duration> reserve) {
        preflight(); // Recheck configuration before each reservation/send, without network or DNS.
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new SampleFailure(503, "ITS_STORE_UNAVAILABLE");
        }
        Duration remaining = reserve.get(); // COMMIT must acknowledge before a physical send is possible.
        if (remaining.isNegative() || remaining.isZero()) {
            throw new SampleFailure(409, "ITS_EXPIRED");
        }
        var builder = HttpRequest.newBuilder(uri).timeout(remaining).header("Accept", "application/json")
                .header("Content-Type", bearer == null ? "application/x-www-form-urlencoded" : "application/json");
        if (bearer != null) {
            builder.header("Authorization", "Bearer " + bearer);
        }
        try {
            return http.send(builder.POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build(),
                    info -> new BoundedBody(5_000_000));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SampleFailure(409, "ITS_REQUEST_INTERRUPTED");
        } catch (HttpTimeoutException e) {
            throw new SampleFailure(409, "ITS_PROVIDER_TIMEOUT");
        } catch (Exception e) {
            throw new SampleFailure(409, "ITS_PROVIDER_RESPONSE_INVALID");
        }
    }
    private JsonNode json(byte[] body) {
        try {
            var n = SampleCodec.readTree(body);
            if (n == null || !n.isObject()) {
                throw new IllegalArgumentException();
            }
            return n;
        } catch (RuntimeException e) {
            throw new SampleFailure(409, "ITS_PROVIDER_RESPONSE_INVALID");
        }
    }
    private String token(Supplier<Duration> reserve) {
        var p = properties;
        String body = "client_id=" + enc(p.getClientId()) + "&grant_type=password&username=" + enc(p.getUsername())
                + "&password=" + enc(p.getPassword());
        var r = send(endpoint(p.getAuthUrl()), body, null, reserve);
        if (r.statusCode() != 200) {
            throw new SampleFailure(409, "ITS_AUTH_FAILED");
        }
        var n = json(r.body());
        var t = n.path("access_token");
        var exp = n.path("expires_in");
        if (!t.isString() || t.asString().length() > 16384 || !t.asString().matches("[-A-Za-z0-9._~+/]+=*")
                || !exp.isIntegralNumber() || exp.asLong() < 1 || exp.asLong() > 86400) {
            throw new SampleFailure(409, "ITS_AUTH_FAILED");
        }
        return t.asString();
    }
    public IotLabClient.Page fetch(SampleCodec.Command c, long rawStream, Supplier<Duration> reserve) {
        preflight();
        URI base = endpoint(properties.getApiUrl());
        URI uri = endpoint(base.toString().replaceAll("/+$", "") + "/observations/dataStreamIds/byRange?startTime="
                + enc(IotLabTimeWindow.format(c.from())) + "&endTime=" + enc(IotLabTimeWindow.format(c.to()))
                + "&top=10&skip=0&count=true");
        HttpResponse<byte[]> r = null;
        for (int i = 0; i < 2; i++) {
            String used = token(reserve);
            r = send(uri, "[" + rawStream + "]", used, reserve);
            if (r.statusCode() != 401) {
                break;
            }
            if (i == 1) {
                throw new SampleFailure(409, "ITS_AUTH_FAILED");
            }
        }
        if (r == null || r.statusCode() != 200) {
            throw new SampleFailure(409, "ITS_PROVIDER_REJECTED");
        }
        var n = json(r.body());
        var count = n.path("count");
        var value = n.path("value");
        if (!count.isIntegralNumber() || !count.canConvertToLong() || count.asLong() < 0
                || count.asLong() > 9007199254740991L || !value.isArray() || value.size() > 10
                || count.asLong() < value.size()) {
            throw new SampleFailure(409, "ITS_PROVIDER_RESPONSE_INVALID");
        }
        List<IotLabClient.Observation> rows = new ArrayList<>();
        for (var row : value) {
            if (!row.isObject()) {
                throw new SampleFailure(409, "ITS_PROVIDER_RESPONSE_INVALID");
            }
            rows.add(new IotLabClient.Observation(field(row, "dataStreamId"), field(row, "id"), field(row, "result"),
                    field(row, "resultTime")));
        }
        return new IotLabClient.Page(count.asLong(), List.copyOf(rows),
                new IotLabClient.RequestMetadata(List.of(rawStream), c.from(), c.to(), 10, 0, 200));
    }
    private static String field(JsonNode n, String k) {
        return n.path(k).isString() ? n.get(k).asString() : null;
    }
    /** Stops accumulation BEFORE exceeding max; cancellation also closes the upstream subscription. */
    static final class BoundedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final int max;
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final CompletableFuture<byte[]> result = new CompletableFuture<>();
        private Flow.Subscription subscription;
        BoundedBody(int max) {
            this.max = max;
        }
        public CompletionStage<byte[]> getBody() {
            return result;
        }
        public void onSubscribe(Flow.Subscription s) {
            if (subscription != null) {
                s.cancel();
                return;
            }
            subscription = s;
            s.request(1);
        }
        public void onNext(List<ByteBuffer> buffers) {
            if (result.isDone()) {
                return;
            }
            for (var b : buffers) {
                if (b.remaining() > max - bytes.size()) {
                    subscription.cancel();
                    result.completeExceptionally(new IllegalStateException("ITS_BODY_LIMIT"));
                    return;
                }
                byte[] chunk = new byte[b.remaining()];
                b.get(chunk);
                bytes.writeBytes(chunk);
            }
            subscription.request(1);
        }
        public void onError(Throwable e) {
            result.completeExceptionally(new IllegalStateException("ITS_BODY_FAILED"));
        }
        public void onComplete() {
            result.complete(bytes.toByteArray());
        }
    }
}
