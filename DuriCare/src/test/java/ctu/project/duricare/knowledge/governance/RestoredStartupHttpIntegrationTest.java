package ctu.project.duricare.knowledge.governance;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.qdrant.client.QdrantClient;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.knowledge.importing.config.ImportTopology;
import ctu.project.duricare.knowledge.importing.service.ImportJson;
import ctu.project.duricare.knowledge.importing.service.ImportPolicy;
import ctu.project.duricare.notification.service.NotificationSender;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.weather.service.WeatherService;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Full local web context against the externally restored fixture; no fixture DDL or real providers. */
@IsolatedDatabaseTest
@EnabledIfSystemProperty(named = "pgstartup.http", matches = "true")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "knowledge.import.enabled=true", "knowledge.publication.api-enabled=true",
        "knowledge.publication.worker-enabled=false", "knowledge.publication.activation-enabled=false",
        "knowledge.publication.bindings.enabled=false", "knowledge.governed-retrieval.enabled=false",
        "knowledge.ingest-on-startup=false", "knowledge.publication.embedding-model-id=TEST-model",
        "knowledge.publication.embedding-model-revision=TEST-fixed", "knowledge.publication.dimension=3",
        "source-identity.metadata-enabled=true", "source-identity.scoped-writer-enabled=false",
        "zone-source.enabled=true", "farm-visual.enabled=true", "weather.history.enabled=true",
        "weather.database.allow-legacy-postgres=true", "weather.collector.enabled=false",
        "weather.backfill.enabled=false", "weather.ai-evidence.enabled=false", "spring.jpa.hibernate.ddl-auto=validate",
        "spring.sql.init.mode=never", "spring.datasource.hikari.connection-timeout=1500", "admin.seed-enabled=false",
        "iotlab.enabled=false", "iotlab.targeted-sync.enabled=false", "iotlab.health-notify=false",
        "agentic-alert.initial-delay-ms=86400000", "refresh-token-cleanup.initial-delay-ms=86400000",
        "iotlab.run-log-prune-initial-delay-ms=86400000", "jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "spring.security.user.password=TEST-unused", "mqtt.broker-url=tcp://127.0.0.1:1", "mqtt.username=TEST",
        "mqtt.password=TEST", "mqtt.topic-filter=TEST/+/sensors", "notification.telegram.bot-token=TEST",
        "notification.telegram.chat-id=TEST", "spring.ai.google.genai.api-key=TEST",
        "spring.ai.google.genai.embedding.api-key=TEST", "spring.ai.deepseek.api-key=TEST",
        "spring.ai.vectorstore.qdrant.api-key=TEST", "spring.ai.vectorstore.qdrant.initialize-schema=false"})
@DirtiesContext
class RestoredStartupHttpIntegrationTest {
    @DynamicPropertySource
    static void restored(DynamicPropertyRegistry r) throws Exception {
        var saved = ImportJson.JSON.readTree(Files.readString(Path.of(System.getProperty("pgstartup.record"))));
        String schema = saved.path("app").asString();
        if (!schema.matches("test_gov002_c_[a-f0-9]{32}")) {
            throw new IllegalStateException("Unsafe fixture");
        }
        r.add("spring.jpa.properties.hibernate.default_schema", () -> schema);
        var dir = Files.createTempDirectory("test-restored-import-");
        var topology = new ImportTopology(1L, "DIRECT", "TEST-restore", "startup_catalog_test", schema,
                ImportPolicy.sha(System.getenv("IOTLAB_TEST_DB_URL")),
                ImportPolicy.sha(System.getenv("IOTLAB_TEST_DB_USERNAME")), Instant.now().toString(), "TEST-operator",
                "TEST-LOCAL-ONLY", "POSTGRES-STARTUP-CATALOG-COMPAT-003", "loopback-fixture");
        var file = dir.resolve("topology.json");
        Files.write(file, ImportJson.bytes(topology));
        r.add("knowledge.import.private-root", () -> dir.resolve("root").toString());
        r.add("knowledge.import.admission.connection-mode", () -> "DIRECT");
        String topologyHash = ImportPolicy.sha(Files.readAllBytes(file));
        r.add("knowledge.import.admission.jdbc-url", () -> System.getenv("IOTLAB_TEST_DB_URL"));
        r.add("knowledge.import.admission.username", () -> System.getenv("IOTLAB_TEST_DB_USERNAME"));
        r.add("knowledge.import.admission.password", () -> System.getenv("IOTLAB_TEST_DB_PASSWORD"));
        r.add("knowledge.import.admission.topology-file", () -> file.toString());
        r.add("knowledge.import.admission.topology-sha256", () -> topologyHash);
    }
    @MockitoBean(name = "mqttClient")
    MqttClient mqtt;
    @MockitoBean
    NotificationSender notifications;
    @MockitoBean
    AgentChatService chat;
    @MockitoBean
    WeatherService weather;
    @MockitoBean
    VectorStore vectors;
    @MockitoBean
    QdrantClient qdrant;
    @Value("${local.server.port}")
    int port;
    @Test
    void fullyStartedRestoredBackendReturnsAnonymous200And401() throws Exception {
        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER).build();
        var results = new ArrayList<Map<String, Object>>();
        for (String path : List.of("/api/auth/csrf", "/api/farms", "/api/admin/owners", "/api/knowledge/sources")) {
            var response = client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                    .timeout(Duration.ofSeconds(10)).GET().build(), HttpResponse.BodyHandlers.discarding());
            int expected = path.equals("/api/auth/csrf") ? 200 : 401;
            results.add(Map.of("path", path, "status", response.statusCode(), "expected", expected));
            assertEquals(expected, response.statusCode());
        }
        Files.writeString(Path.of(System.getProperty("pgstartup.httpOutput")),
                ImportJson.JSON.writeValueAsString(Map.of("status", "PASS", "checks", results, "providers", "MOCKED",
                        "businessWritesByRequests", 0, "runtime", "LOCAL_RESTORED_FIXTURE")));
    }
}
