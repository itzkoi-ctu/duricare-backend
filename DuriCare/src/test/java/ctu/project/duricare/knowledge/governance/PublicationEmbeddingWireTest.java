package ctu.project.duricare.knowledge.governance;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

import ctu.project.duricare.knowledge.publication.client.SpringAiPublicationEmbedding;
import ctu.project.duricare.knowledge.publication.dto.PublicationDtos;
import ctu.project.duricare.knowledge.publication.dto.PublicationWork;
import ctu.project.duricare.knowledge.publication.service.PublicationCanonical;
import ctu.project.duricare.knowledge.publication.service.PublicationCodecTestAccess;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Real cached SDK -> localhost synthetic HTTP, never a Google endpoint. */
class PublicationEmbeddingWireTest {
    HttpServer server;
    Client client;
    final List<JsonNode> requests = new ArrayList<>();
    final List<String> paths = new ArrayList<>();
    final AtomicInteger count = new AtomicInteger();
    int status = 200;
    String body = "{\"embeddings\":[{\"values\":[1,0,0]}],\"embedding\":{\"values\":[1,0,0]}}";
    final PublicationDtos.Fingerprint fingerprint = new PublicationDtos.Fingerprint(1, "gemini-embedding-001", "001", 3,
            "COSINE", "TEST-governed");

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", e -> {
            count.incrementAndGet();
            paths.add(e.getRequestURI().getRawPath());
            requests.add(PublicationCodecTestAccess.JSON
                    .readTree(new String(e.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            byte[] result = body.getBytes(StandardCharsets.UTF_8);
            e.getResponseHeaders().add("Content-Type", "application/json");
            if (status == 307) {
                e.getResponseHeaders().add("Location",
                        "http://127.0.0.1:" + server.getAddress().getPort() + "/TEST-redirect");
            }
            e.sendResponseHeaders(status, result.length);
            e.getResponseBody().write(result);
            e.close();
        });
        server.start();
        client = SpringAiPublicationEmbedding.boundedClient("TEST-no-real-secret",
                "http://127.0.0.1:" + server.getAddress().getPort());
    }
    @AfterEach
    void stop() {
        if (client != null) {
            client.close();
        }
        if (server != null) {
            server.stop(0);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"RETRIEVAL_DOCUMENT", "RETRIEVAL_QUERY"})
    void exactSdkRequestPinsModelTaskDimensionAndUnmodifiedContent(String task) {
        var port = new SpringAiPublicationEmbedding(client, fingerprint, task);
        assertThat(count.get()).isZero();
        String text = " TEST Sầu e\u0301\n😀 ";
        assertThat(port.embed(text)).containsExactly(1, 0, 0);
        assertThat(count.get()).isEqualTo(1);
        assertThat(paths).hasSize(1).first().asString().contains("/models/gemini-embedding-001:");
        var request = requests.get(0);
        var input = request.has("requests") ? request.path("requests").get(0) : request;
        assertThat(input.path("taskType").asText()).isEqualTo(task);
        assertThat(input.path("outputDimensionality").asInt()).isEqualTo(3);
        assertThat(input.path("content").path("parts").get(0).path("text").asText()).isEqualTo(text);
        assertThat(input.has("title")).isFalse();
        assertThat(input.has("autoTruncate")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(ints = {429, 503, 408, 400, 307})
    void failuresAreSanitizedSingleAttemptAndNeverFallback(int code) {
        status = code;
        body = "{\"error\":{\"code\":" + code + ",\"status\":\"TEST_ERROR\",\"message\":\"TEST PRIVATE SECRET\"}}";
        var port = new SpringAiPublicationEmbedding(client, fingerprint, "RETRIEVAL_DOCUMENT");
        assertThatThrownBy(() -> port.embed("TEST content")).isInstanceOfSatisfying(PublicationWork.Failure.class,
                f -> {
                    assertThat(f.getMessage()).doesNotContain("PRIVATE", "SECRET");
                    assertThat(f.getCause()).isNull();
                    assertThat(f.permanent()).isEqualTo(code == 400 || code == 307);
                });
        assertThat(count.get()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"embeddings\":[]}", "{\"embeddings\":[{\"values\":[1]}]}",
            "{\"embeddings\":[{\"values\":[1,0,0]},{\"values\":[1,0,0]}]}",
            "{\"embeddings\":[{\"values\":[1,0,0],\"statistics\":{\"truncated\":true}}]}",
            "{\"embeddings\":[{\"values\":[null,0,0]}]}", "{\"embeddings\":[{\"values\":[\"NaN\",0,0]}]}"})
    void malformedPartialAndTruncatedResponsesReject(String response) {
        body = response;
        assertThatThrownBy(
                () -> new SpringAiPublicationEmbedding(client, fingerprint, "RETRIEVAL_DOCUMENT").embed("TEST exact"))
                .isInstanceOf(PublicationWork.Failure.class);
        assertThat(count.get()).isEqualTo(1);
    }
}
