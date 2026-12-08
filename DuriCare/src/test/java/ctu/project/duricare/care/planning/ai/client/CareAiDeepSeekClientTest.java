package ctu.project.duricare.care.planning.ai.client;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import ctu.project.duricare.care.planning.ai.service.CareAiOutputDiagnostic.Reason;
import ctu.project.duricare.care.planning.CareAiTestData;
import ctu.project.duricare.care.planning.ai.service.CareAiPrompt;
import ctu.project.duricare.care.planning.service.CareCommandCodec;
import ctu.project.duricare.care.planning.service.CarePlanDocuments;

import static org.assertj.core.api.Assertions.assertThat;

class CareAiDeepSeekClientTest {
    @ParameterizedTest
    @ValueSource(ints = {200, 401, 408, 429, 500, 503})
    void oneActualHttpRequestNoToolsOrRetry(int status) throws Exception {
        var requests = new AtomicInteger();
        var bodies = new CopyOnWriteArrayList<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/chat", exchange -> {
            requests.incrementAndGet();
            bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            var response = CarePlanDocuments.object().put("model", "test-model");
            var message = CarePlanDocuments.object().put("content", "{}");
            response.set("choices", CareCommandCodec.JSON.createArrayNode()
                    .add(CarePlanDocuments.object().put("finish_reason", "stop").set("message", message)));
            byte[] bytes = response.toString().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        try {
            var client = new CareAiDeepSeekClient("TEST-ONLY-NOT-A-CREDENTIAL", "test-model",
                    URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/chat"), Duration.ofSeconds(2));
            var reply = client.generate(CareAiTestData.context().toString(), new AtomicBoolean());
            assertThat(reply.disposition()).isEqualTo(status == 200 ? "RETURNED" : "FAILED");
            assertThat(requests.get()).isEqualTo(1);
            var sent = CareCommandCodec.JSON.readTree(bodies.get(0));
            assertThat(sent.has("tools")).isFalse();
            assertThat(sent.get("max_tokens").asInt()).isEqualTo(4096);
            assertThat(sent.get("stream").asBoolean()).isFalse();
        } finally {
            server.stop(0);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"choices", "finish", "model", "tools", "nontext", "oversize", "syntax", "usage", "blank"})
    void providerEnvelopeDiagnosticsKeepOneDispatchAndUsageSemantics(String scenario) throws Exception {
        var requests = new AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/chat", exchange -> {
            requests.incrementAndGet();
            var sent = CareCommandCodec.JSON.readTree(exchange.getRequestBody().readAllBytes());
            assertThat(sent.at("/messages/0/content").asString())
                    .isEqualTo(CareAiPrompt.system(CareAiTestData.context()));
            assertThat(sent.at("/response_format/type").asString()).isEqualTo("json_object");
            assertThat(sent.has("tools")).isFalse();
            var response = CarePlanDocuments.object().put("model", scenario.equals("model") ? "unexpected" : "test");
            var message = CarePlanDocuments.object().put("content", scenario.equals("blank") ? "  " : "{}");
            if (scenario.equals("tools")) {
                message.set("tool_calls", CareCommandCodec.JSON.createArrayNode());
            }
            if (scenario.equals("nontext")) {
                message.put("content", false);
            }
            if (scenario.equals("oversize")) {
                message.put("content", "x".repeat(65537));
            }
            var choices = CareCommandCodec.JSON.createArrayNode();
            choices.add(CarePlanDocuments.object().put("finish_reason", scenario.equals("finish") ? "length" : "stop")
                    .set("message", message));
            if (scenario.equals("choices")) {
                choices.add(choices.get(0).deepCopy());
            }
            response.set("choices", choices);
            response.set("usage", CarePlanDocuments.object().put("prompt_tokens", 7558).put("completion_tokens", 1336));
            byte[] bytes = (scenario.equals("syntax") ? "not JSON private upstream error" : response.toString())
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        try {
            var client = new CareAiDeepSeekClient("FICTIONAL-TEST-CREDENTIAL", "test",
                    URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/chat"), Duration.ofSeconds(3));
            var result = client.generate(CareAiTestData.context().toString(), new AtomicBoolean());
            assertThat(requests.get()).isEqualTo(1);
            if (scenario.equals("usage") || scenario.equals("blank")) {
                assertThat(result.disposition()).isEqualTo("RETURNED");
                assertThat(result.inputTokens()).isEqualTo(7558L);
                assertThat(result.outputTokens()).isEqualTo(1336L);
                assertThat(result.diagnostic()).isNull();
            } else {
                var expected = switch (scenario) {
                    case "choices" -> Reason.PROVIDER_CHOICES;
                    case "finish" -> Reason.PROVIDER_FINISH;
                    case "model" -> Reason.PROVIDER_MODEL;
                    case "tools", "nontext" -> Reason.PROVIDER_MESSAGE;
                    case "oversize" -> Reason.PROVIDER_CONTENT_SIZE;
                    default -> Reason.PROVIDER_RESPONSE_UNREADABLE;
                };
                assertThat(result.disposition()).isEqualTo(scenario.equals("syntax") ? "UNKNOWN" : "INVALID");
                assertThat(result.diagnostic().reason()).isEqualTo(expected);
                assertThat(result.content()).isNull();
                assertThat(result.inputTokens()).isNull();
                assertThat(result.outputTokens()).isNull();
            }
        } finally {
            server.stop(0);
        }
    }

    @Test
    void cancellationDuringActualHttpDoesNotReturnOrReplayLateBody() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var requests = new AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/chat", exchange -> {
            requests.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
            entered.countDown();
            try {
                release.await(5, TimeUnit.SECONDS);
                byte[] bytes = "{}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (java.io.IOException cancelled) {
                // The client has deliberately closed its sole request.
            } finally {
                exchange.close();
            }
        });
        server.start();
        var cancelled = new AtomicBoolean();
        try {
            var client = new CareAiDeepSeekClient("FICTIONAL-TEST-CREDENTIAL", "test",
                    URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/chat"), Duration.ofSeconds(15));
            var reply = CompletableFuture
                    .supplyAsync(() -> client.generate(CareAiTestData.context().toString(), cancelled));
            // Cold class loading on a read-only Windows bind mount precedes the actual HTTP dispatch.
            assertThat(entered.await(30, TimeUnit.SECONDS)).isTrue();
            cancelled.set(true);
            var result = reply.get(2, TimeUnit.SECONDS);
            assertThat(result.disposition()).isEqualTo("UNKNOWN");
            assertThat(result.content()).isNull();
            assertThat(requests.get()).isEqualTo(1);
        } finally {
            release.countDown();
            server.stop(0);
        }
    }

    @Test
    void invalidContextAndPromptBoundsDoNotDispatchAnyHttpRequest() throws Exception {
        var calls = new AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/chat", exchange -> {
            calls.incrementAndGet();
            exchange.sendResponseHeaders(501, -1);
            exchange.close();
        });
        server.start();
        try {
            var client = new CareAiDeepSeekClient("FICTIONAL", "test",
                    URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/chat"), Duration.ofSeconds(3));
            for (String input : new String[]{"{}", "not JSON", "x".repeat(49153)}) {
                assertThat(client.generate(input, new AtomicBoolean()).disposition()).isEqualTo("INVALID");
            }
            assertThat(calls.get()).isZero();
        } finally {
            server.stop(0);
        }
    }

    @Test
    void preCancelledTransportNeverDispatches() {
        var client = new CareAiDeepSeekClient("TEST", "test-model", URI.create("http://127.0.0.1:9/chat"),
                Duration.ofMillis(100));
        assertThat(client.generate(CareAiTestData.context().toString(), new AtomicBoolean(true)).disposition())
                .isEqualTo("UNKNOWN");
    }
    @Test
    void actualHttpAcceptsExactUtf8EnvelopeLimitAndRejectsOneByteMoreWithoutRetry() throws Exception {
        var calls = new AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/chat", exchange -> {
            calls.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
            var response = CarePlanDocuments.object().put("model", "test");
            response.set("choices", CareCommandCodec.JSON.createArrayNode().add(CarePlanDocuments.object()
                    .put("finish_reason", "stop").set("message", CarePlanDocuments.object().put("content", "{}"))));
            byte[] bytes = response.toString().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        try {
            var context = CareAiTestData.context().put("padding", "");
            int remaining = 49152 - context.toString().getBytes(StandardCharsets.UTF_8).length;
            String padding = "é".repeat(remaining / 2) + "x".repeat(remaining % 2);
            context.put("padding", padding);
            assertThat(context.toString().getBytes(StandardCharsets.UTF_8)).hasSize(49152);
            var client = new CareAiDeepSeekClient("FICTIONAL", "test",
                    URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/chat"), Duration.ofSeconds(15));
            assertThat(client.generate(context.toString(), new AtomicBoolean()).disposition()).isEqualTo("RETURNED");
            context.put("padding", padding + "x");
            assertThat(client.generate(context.toString(), new AtomicBoolean()).disposition()).isEqualTo("INVALID");
            assertThat(calls.get()).isEqualTo(1);
        } finally {
            server.stop(0);
        }
    }

}
