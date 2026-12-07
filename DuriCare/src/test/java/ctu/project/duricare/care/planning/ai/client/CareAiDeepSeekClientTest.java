package ctu.project.duricare.care.planning.ai.client;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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
            var reply = client.generate("{}", new AtomicBoolean());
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

    @Test
    void preCancelledTransportNeverDispatches() {
        var client = new CareAiDeepSeekClient("TEST", "test-model", URI.create("http://127.0.0.1:9/chat"),
                Duration.ofMillis(100));
        assertThat(client.generate("{}", new AtomicBoolean(true)).disposition()).isEqualTo("UNKNOWN");
    }
}
