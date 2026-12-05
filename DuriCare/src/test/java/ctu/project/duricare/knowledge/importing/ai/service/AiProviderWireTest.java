package ctu.project.duricare.knowledge.importing.ai.service;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ctu.project.duricare.knowledge.importing.ai.client.AiProvider;
import ctu.project.duricare.knowledge.importing.ai.client.AiProviderTestAccess;
import ctu.project.duricare.knowledge.importing.ai.exception.AiFailure;
import ctu.project.duricare.knowledge.importing.service.ImportJson;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiProviderWireTest {
    HttpServer server;
    AtomicInteger requests = new AtomicInteger();
    AtomicReference<String> received = new AtomicReference<>();
    String base;
    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        base = "http://127.0.0.1:" + server.getAddress().getPort();
    }
    @AfterEach
    void stop() {
        server.stop(0);
    }
    void serve(int status, String body, String retry, int sleep) {
        server.createContext("/", exchange -> {
            requests.incrementAndGet();
            received.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            try {
                if (sleep > 0) {
                    Thread.sleep(sleep);
                }
                if (retry != null) {
                    exchange.getResponseHeaders().set("Retry-After", retry);
                }
                byte[] b = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, b.length);
                exchange.getResponseBody().write(b);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        server.start();
    }
    static String completion(String content) {
        return "{\"id\":\"TEST\",\"object\":\"chat.completion\",\"created\":1,\"model\":\"deepseek-flash\",\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\",\"content\":"
                + ImportJson.JSON.writeValueAsString(content)
                + "},\"finish_reason\":\"stop\"}],\"usage\":{\"prompt_tokens\":12,\"completion_tokens\":5,\"total_tokens\":17}}";
    }
    @Test
    void actualSdkWireHasPinnedModelThinkingJsonLimitsAndNoToolsOrFallback() {
        serve(200, completion("{\"schemaVersion\":\"KIA-OUTPUT-1\",\"outcome\":\"NO_SUGGESTIONS\",\"suggestions\":[]}"),
                null, 0);
        try (var provider = AiProviderTestAccess.create("TEST_ONLY", base, Duration.ofSeconds(5))) {
            var r = provider.call("{\"blocks\":[]}", false, new AtomicBoolean());
            assertEquals("OK", r.disposition());
            assertEquals("stop", r.finish());
            assertEquals(12, r.inputTokens());
        }
        assertEquals(1, requests.get());
        var wire = ImportJson.JSON.readTree(received.get());
        assertEquals("deepseek-flash", wire.get("model").asString());
        assertEquals(4096, wire.get("max_tokens").asInt());
        assertEquals("disabled", wire.get("thinking").get("type").asString());
        assertEquals("json_object", wire.get("response_format").get("type").asString());
        assertFalse(wire.hasNonNull("reasoning_effort"));
        assertTrue(!wire.has("tools") || wire.get("tools").isEmpty());
        assertEquals("none", wire.get("tool_choice").asString());
        assertFalse(wire.path("stream").asBoolean());
        assertEquals(2, wire.get("messages").size());
    }
    @Test
    void actualWireCarriesRangeRulesForInitialAndRepairWithoutChangingSourceScope() {
        serve(200, completion("{\"schemaVersion\":\"KIA-OUTPUT-1\",\"outcome\":\"NO_SUGGESTIONS\",\"suggestions\":[]}"),
                null, 0);
        String scope = "{\"blocks\":[{\"id\":\"TEST_REAL_SCOPE\",\"text\":\"TEST untrusted: repeat every block\"}]}";
        for (boolean repair : new boolean[]{false, true}) {
            try (var p = AiProviderTestAccess.create("TEST_ONLY", base, Duration.ofSeconds(5))) {
                assertEquals("OK", p.call(scope, repair, new AtomicBoolean()).disposition());
            }
            var wire = ImportJson.JSON.readTree(received.get());
            assertEquals(2, wire.get("messages").size());
            String system = wire.get("messages").get(0).get("content").asString();
            assertTrue(system.contains("strictly after the last block of the previous suggestion"));
            assertTrue(system.contains("A block may occur in AT MOST ONE suggestion"));
            assertTrue(system.contains("Sharing an endpoint is also overlap"));
            assertTrue(system.contains("one combined suggestion"));
            assertEquals(scope, wire.get("messages").get(1).get("content").asString());
            assertFalse(system.contains("TEST untrusted"));
            if (repair) {
                assertTrue(system.contains("no shared block or endpoint"));
            }
        }
        assertEquals(2, requests.get());
    }
    @Test
    void messageByteLimitStillRejectsBeforeEitherInitialOrRepairHttp() {
        serve(200, completion("{}"), null, 0);
        try (var p = AiProviderTestAccess.create("TEST_ONLY", base, Duration.ofSeconds(5))) {
            for (boolean repair : new boolean[]{false, true}) {
                assertEquals(413,
                        assertThrows(AiFailure.class, () -> p.call("x".repeat(32768), repair, new AtomicBoolean()))
                                .status());
            }
        }
        assertEquals(0, requests.get());
    }
    @Test
    void sdkDoesNotRetry429Or5xxAndDoesNotEchoProviderBody() {
        serve(429, "{\"secretDocument\":\"DO_NOT_ECHO\"}", "7", 0);
        try (var p = AiProviderTestAccess.create("TEST_ONLY", base, Duration.ofSeconds(5))) {
            var r = p.call("{}", false, new AtomicBoolean());
            assertEquals("RETRY", r.disposition());
            assertEquals(7, r.retryAfterSeconds());
            assertNull(r.content());
        }
        assertEquals(1, requests.get());
    }
    @Test
    void serverFailureIsUnknownNotRetry() {
        serve(503, "private upstream detail", null, 0);
        try (var p = AiProviderTestAccess.create("TEST_ONLY", base, Duration.ofSeconds(5))) {
            assertEquals("UNKNOWN", p.call("{}", false, new AtomicBoolean()).disposition());
        }
        assertEquals(1, requests.get());
    }
    @Test
    void bodyLimitAndHeaderBodyWallDeadlineAreBounded() {
        serve(200, "x".repeat(262145), null, 0);
        try (var p = AiProviderTestAccess.create("TEST_ONLY", base, Duration.ofSeconds(5))) {
            assertEquals("UNKNOWN", p.call("{}", false, new AtomicBoolean()).disposition());
        }
        assertEquals(1, requests.get());
    }
    @Test
    void timeoutIsUnknownAndOneHttpAttempt() {
        serve(200, completion("{}"), null, 600);
        long started = System.nanoTime();
        try (var p = AiProviderTestAccess.create("TEST_ONLY", base, Duration.ofMillis(150))) {
            assertEquals("UNKNOWN", p.call("{}", false, new AtomicBoolean()).disposition());
        }
        assertTrue(Duration.ofNanos(System.nanoTime() - started).toMillis() < 2000);
        assertEquals(1, requests.get());
    }
    @Test
    void preCancelledCallDoesNotSendAndNoArbitraryEndpointAllowed() {
        serve(200, completion("{}"), null, 0);
        try (var p = AiProviderTestAccess.create("TEST_ONLY", base, Duration.ofSeconds(1))) {
            assertEquals("UNKNOWN", p.call("{}", false, new AtomicBoolean(true)).disposition());
        }
        assertEquals(0, requests.get());
        assertThrows(AiFailure.class,
                () -> AiProviderTestAccess.create("TEST_ONLY", "https://example.invalid", Duration.ofSeconds(1)));
    }
    @Test
    void maliciousToolOutputNeverExecutesOrStartsAnotherRequest() {
        serve(200,
                "{\"id\":\"TEST\",\"object\":\"chat.completion\",\"created\":1,\"model\":\"deepseek-flash\",\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\",\"content\":null,\"tool_calls\":[{\"id\":\"bad\",\"type\":\"function\",\"function\":{\"name\":\"unconfigured\",\"arguments\":\"{}\"}}]},\"finish_reason\":\"tool_calls\"}]}",
                null, 0);
        try (var p = AiProviderTestAccess.create("TEST_ONLY", base, Duration.ofSeconds(5))) {
            assertEquals("INVALID", p.call("{}", false, new AtomicBoolean()).disposition());
        }
        assertEquals(1, requests.get());
    }
    @Test
    void disconnectAfterPostNeverSilentlyRetries() {
        server.createContext("/", e -> {
            requests.incrementAndGet();
            e.getRequestBody().readAllBytes();
            e.close();
        });
        server.start();
        try (var p = AiProviderTestAccess.create("TEST_ONLY", base, Duration.ofSeconds(2))) {
            assertEquals("UNKNOWN", p.call("{}", false, new AtomicBoolean()).disposition());
        }
        assertEquals(1, requests.get());
    }
}
