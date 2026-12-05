package ctu.project.duricare.telemetry.iotlab.sample.client;

import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.SSLHandshakeException;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;

import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;
import ctu.project.duricare.telemetry.iotlab.sample.service.SampleCodec;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.calls;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SampleTransportSecurityTest {
    SampleCodec.Command command() {
        var b = new TreeMap<String, String>();
        b.putAll(Map.of("contractVersion", "ITS-1", "kind", "CAPTURE_SAMPLE", "mappingId", "1",
                "expectedMappingVersion", "0", "sourceStreamId", "1", "assignmentId", "1", "expectedAssignmentVersion",
                "1", "sensorId", "1", "zoneCode", "TEST-TLS"));
        b.putAll(Map.of("reason", "TEST", "from", "2026-11-01T00:00:00.000Z", "to", "2026-11-01T01:00:00.000Z"));
        return new SampleCodec.Command(UUID.randomUUID(), Collections.unmodifiableSortedMap(b));
    }
    IotLabProperties p(String auth, String api) {
        var p = new IotLabProperties();
        p.setUsername("TEST");
        p.setPassword("TEST-only");
        p.setAuthUrl(auth);
        p.setApiUrl(api);
        return p;
    }
    @Test
    void tlsHandshakeFailureHasNoHttpDowngradeOrRetry() throws Exception {
        var p = p("https://example.invalid/auth", "https://example.invalid/api");
        var transport = new SampleTransport(p, new SampleTransportPolicy(true, "ignored-for-HTTPS"));
        var mock = mock(HttpClient.class);
        var field = SampleTransport.class.getDeclaredField("http");
        field.setAccessible(true);
        field.set(transport, mock);
        when(mock.send(any(HttpRequest.class), ArgumentMatchers.<HttpResponse.BodyHandler<byte[]>>any()))
                .thenThrow(new SSLHandshakeException("TEST-invalid-cert"));
        var reserves = new AtomicInteger();
        assertThatThrownBy(() -> transport.fetch(command(), 1, () -> {
            reserves.incrementAndGet();
            return Duration.ofSeconds(2);
        })).hasMessage("ITS_PROVIDER_RESPONSE_INVALID").hasNoCause();
        var captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(mock, times(1)).send(captor.capture(), any());
        assertThat(captor.getValue().uri().getScheme()).isEqualTo("https");
        assertThat(reserves).hasValue(1);
    }
    @Test
    void realRedirectCannotForwardAuthenticationCredentials() throws Exception {
        var calls = new AtomicInteger();
        var redirected = new AtomicInteger();
        var victim = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        victim.createContext("/stolen", e -> {
            redirected.incrementAndGet();
            e.sendResponseHeaders(200, -1);
            e.close();
        });
        victim.start();
        provider.createContext("/auth", e -> {
            calls.incrementAndGet();
            e.getRequestBody().readAllBytes();
            e.getResponseHeaders().add("Location", "http://127.0.0.1:" + victim.getAddress().getPort() + "/stolen");
            e.sendResponseHeaders(302, -1);
            e.close();
        });
        provider.start();
        try {
            String base = "http://127.0.0.1:" + provider.getAddress().getPort();
            var p = p(base + "/auth", base);
            var transport = new SampleTransport(p,
                    new SampleTransportPolicy(true, SampleTransportPolicy.hash(p.getAuthUrl(), p.getApiUrl())));
            var reserves = new AtomicInteger();
            assertThatThrownBy(() -> transport.fetch(command(), 1, () -> {
                reserves.incrementAndGet();
                return Duration.ofSeconds(2);
            })).hasMessage("ITS_AUTH_FAILED");
            assertThat(calls).hasValue(1);
            assertThat(redirected).hasValue(0);
            assertThat(reserves).hasValue(1);
        } finally {
            provider.stop(0);
            victim.stop(0);
        }
    }
}
