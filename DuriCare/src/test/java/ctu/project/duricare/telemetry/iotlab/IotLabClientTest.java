package ctu.project.duricare.telemetry.iotlab;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ctu.project.duricare.telemetry.iotlab.client.IotLabClient;
import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;

import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.MutableClock;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.NOW;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.Server;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.client;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.properties;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.respond;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IotLabClientTest {
    Server server;
    IotLabProperties p;
    MutableClock clock;
    IotLabClient client;
    AtomicInteger authentications = new AtomicInteger();

    @BeforeEach
    void setup() throws Exception {
        server = new Server();
        p = properties(server.base());
        clock = new MutableClock();
        client = client(p, clock);
        server.route("/token", exchange -> {
            authentications.incrementAndGet();
            assertThat(exchange.getRequestMethod()).isEqualTo("POST");
            assertThat(exchange.getRequestHeaders().getFirst("Content-Type"))
                    .isEqualTo("application/x-www-form-urlencoded");
            String body = URLDecoder.decode(
                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8),
                    StandardCharsets.UTF_8);
            assertThat(body).contains("grant_type=password", "client_id=iotlab", "username=TEST-user",
                    "password=" + p.getPassword());
            respond(exchange, 200,
                    "{\"access_token\":\"TEST-token-" + authentications.get() + "\",\"expires_in\":1800}");
        });
    }

    @AfterEach
    void close() {
        if (server != null) {
            server.close();
        }
    }

    private IotLabClient.Page fetch() {
        return client.fetchObservations(List.of(104L, 105L), NOW.minusSeconds(60), NOW, 90, 0);
    }

    @Test
    void postBodyQueryHeadersResponseAndCountMatchVerifiedContract() {
        server.route("/observations/dataStreamIds/byRange", exchange -> {
            assertThat(exchange.getRequestMethod()).isEqualTo("POST");
            assertThat(exchange.getRequestURI().getPath()).isEqualTo("/observations/dataStreamIds/byRange");
            assertThat(URLDecoder.decode(exchange.getRequestURI().getRawQuery(), StandardCharsets.UTF_8)).isEqualTo(
                    "startTime=2026-10-11T11:59:00.000Z&endTime=2026-10-11T12:00:00.000Z&top=90&skip=0&count=true");
            assertThat(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8))
                    .isEqualTo("[104,105]");
            assertThat(exchange.getRequestHeaders().getFirst("Authorization")).isEqualTo("Bearer TEST-token-1");
            assertThat(exchange.getRequestHeaders().getFirst("Accept")).isEqualTo("application/json");
            assertThat(exchange.getRequestHeaders().getFirst("Content-Type")).isEqualTo("application/json");
            respond(exchange, 200,
                    "{\"count\":2709,\"value\":[{\"dataStreamId\":\"104\",\"id\":\"TEST-id\",\"result\":\"26.4 °C\",\"resultTime\":\"2026-10-11T11:15:48.888Z[UTC]\"}]}");
        });
        var page = fetch();
        assertThat(page.count()).isEqualTo(2709);
        assertThat(page.rows()).hasSize(1);
        assertThat(page.rows().get(0).result()).isEqualTo("26.4 °C");
        assertThat(page.request().httpStatus()).isEqualTo(200);
    }

    @Test
    void cachesTokenAndRenewsSixtySecondsBeforeExpiry() {
        server.route("/observations/dataStreamIds/byRange", e -> respond(e, 200, "{\"count\":0,\"value\":[]}"));
        fetch();
        clock.now = NOW.plusSeconds(1739);
        fetch();
        assertThat(authentications.get()).isEqualTo(1);
        clock.now = NOW.plusSeconds(1740);
        fetch();
        assertThat(authentications.get()).isEqualTo(2);
    }

    @Test
    void simultaneousRequestsAuthenticateOnlyOnce() throws Exception {
        server.route("/observations/dataStreamIds/byRange", e -> respond(e, 200, "{\"count\":0,\"value\":[]}"));
        var pool = Executors.newFixedThreadPool(6);
        try {
            var calls = new ArrayList<Future<?>>();
            for (int i = 0; i < 6; i++) {
                calls.add(pool.submit(this::fetch));
            }
            for (var call : calls) {
                call.get(5, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(authentications.get()).isEqualTo(1);
    }

    @Test
    void unauthorizedInvalidatesTokenAuthenticatesAndRetriesOnce() {
        var calls = new AtomicInteger();
        server.route("/observations/dataStreamIds/byRange", e -> {
            int call = calls.incrementAndGet();
            assertThat(e.getRequestHeaders().getFirst("Authorization")).isEqualTo("Bearer TEST-token-" + call);
            respond(e, call == 1 ? 401 : 200, call == 1 ? "secret remote error" : "{\"count\":0,\"value\":[]}");
        });
        fetch();
        assertThat(calls.get()).isEqualTo(2);
        assertThat(authentications.get()).isEqualTo(2);
    }

    @Test
    void secondUnauthorizedFailsWithoutThirdAttempt() {
        var calls = new AtomicInteger();
        server.route("/observations/dataStreamIds/byRange", e -> {
            calls.incrementAndGet();
            respond(e, 401, "TEST-secret");
        });
        assertThatThrownBy(this::fetch).hasMessage("API_UNAUTHORIZED_AFTER_RETRY").hasCause(null);
        assertThat(calls.get()).isEqualTo(2);
        assertThat(authentications.get()).isEqualTo(2);
    }

    @Test
    void requestTimeoutIsControlled() {
        p.setRequestTimeout(Duration.ofMillis(150));
        server.route("/observations/dataStreamIds/byRange", e -> {
            try {
                Thread.sleep(600);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            e.close();
        });
        assertThatThrownBy(this::fetch).hasMessage("REQUEST_TIMEOUT").hasCause(null);
    }

    @Test
    void rejectsMalformedJsonAndMissingCountWithoutExposingBody() {
        var calls = new AtomicInteger();
        server.route("/observations/dataStreamIds/byRange",
                e -> respond(e, 200, calls.incrementAndGet() == 1 ? "TEST-secret-password" : "{\"value\":[]}"));
        assertThatThrownBy(this::fetch).hasMessage("RESPONSE_JSON_INVALID").hasCause(null);
        assertThatThrownBy(this::fetch).hasMessage("OBSERVATIONS_RESPONSE_INVALID");
    }

    @Test
    void unexpectedHttpStatusDoesNotRetryOrExposeResponse() {
        var calls = new AtomicInteger();
        server.route("/observations/dataStreamIds/byRange", e -> {
            calls.incrementAndGet();
            respond(e, 500, "TEST-secret-token");
        });
        assertThatThrownBy(this::fetch).hasMessage("OBSERVATIONS_HTTP_FAILURE").hasCause(null);
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void stationResponseUsesSuppliedSampleAndGetMethod() throws Exception {
        String sample = new String(getClass().getResourceAsStream("/iotlab/station22-sample.json").readAllBytes(),
                StandardCharsets.UTF_8);
        server.route("/stations/22", e -> {
            assertThat(e.getRequestMethod()).isEqualTo("GET");
            respond(e, 200, sample);
        });
        assertThat(client.fetchStation(22)).contains(new IotLabClient.StationStream(104, 1),
                new IotLabClient.StationStream(105, 4));
        assertThat(client.fetchStation(22)).noneMatch(s -> s.streamId() == 95);
    }

    @Test
    void stationUnknownStructureIsReportedAsUnverified() {
        server.route("/stations/22", e -> respond(e, 200, "{\"streams\":[]}"));
        assertThatThrownBy(() -> client.fetchStation(22)).hasMessage("STATION_STRUCTURE_UNVERIFIED");
    }

    @Test
    void configurationRejectsCredentialBearingUrlsAndMissingCredentialsSafely() {
        p.setApiUrl("http://user:TEST-secret@example.invalid/api");
        assertThatThrownBy(p::validateForUse).hasMessage("CONFIG_ENDPOINT_INVALID");
        p.setPassword("");
        assertThatThrownBy(p::validateForUse).hasMessage("CONFIG_CREDENTIAL_MISSING");
    }
}
