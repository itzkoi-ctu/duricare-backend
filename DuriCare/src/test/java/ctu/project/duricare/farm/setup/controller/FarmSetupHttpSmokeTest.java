package ctu.project.duricare.farm.setup.controller;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;

import io.qdrant.client.QdrantClient;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.farm.setup.repository.FarmSetupDatabase;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.notification.service.NotificationSender;
import ctu.project.duricare.testing.HistoricalJpaFixture;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;
import ctu.project.duricare.weather.service.WeatherService;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.in;

/** Real embedded backend and loopback HTTP, with every external consumer replaced/disabled. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {"server.address=127.0.0.1",
        "spring.profiles.active=local", "jwt.allow-ephemeral-key=true", "admin.seed-enabled=false",
        "knowledge.ingest-on-startup=false", "knowledge.governance.enabled=false",
        "knowledge.publication.api-enabled=false", "knowledge.publication.worker-enabled=false",
        "knowledge.publication.activation-enabled=false", "knowledge.governed-retrieval.enabled=false",
        "knowledge.publication.bindings-enabled=false", "knowledge.import.enabled=false", "iotlab.enabled=false",
        "agentic-alert.enabled=false", "farm-visual.enabled=false", "weather.history-enabled=false",
        "weather.collector-enabled=false", "weather.backfill-enabled=false", "weather.ai-evidence-enabled=false",
        "agentic-alert.initial-delay-ms=86400000", "refresh-token-cleanup.initial-delay-ms=86400000",
        "iotlab.run-log-prune-initial-delay-ms=86400000", "spring.ai.vectorstore.qdrant.initialize-schema=false",
        "mqtt.broker-url=tcp://127.0.0.1:1", "mqtt.username=TEST-unused", "mqtt.password=TEST-unused",
        "mqtt.topic-filter=durian/+/sensors", "telegram.bot-token=TEST-unused", "telegram.chat-id=TEST-unused",
        "spring.security.user.password=TEST-unused", "cors.allowed-origins=http://localhost:5199"})
@IsolatedDatabaseTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Import(FarmSetupHttpSmokeTest.FixtureConfig.class)
class FarmSetupHttpSmokeTest {
    static final String APP = "test_knowledge_" + UUID.randomUUID().toString().replace("-", "");
    static final String RECEIPTS = "test_fs_http_" + UUID.randomUUID().toString().replace("-", "");
    static final String PASSWORD = "TEST-only-farm-http-password-123";
    static final JsonMapper JSON = JsonMapper.builder().build();
    static final List<Map<String, Object>> TRACE = new ArrayList<>();
    @TestConfiguration(proxyBeanMethods = false)
    static class FixtureConfig {
        @Bean
        @Primary
        FarmSetupDatabase httpFixtureDatabase(DataSource ds, PlatformTransactionManager tx) {
            return new FarmSetupDatabase(ds, tx, APP, RECEIPTS);
        }
    }
    @DynamicPropertySource
    static void fixture(DynamicPropertyRegistry p) throws Exception {
        TestDatabaseGuard.validateConfigured();
        String role = System.getenv("IOTLAB_TEST_DB_USERNAME");
        if (role == null || !role.matches("test_[a-z0-9_]+")) {
            throw new IllegalStateException("Refuse unverified test fixture role");
        }
        try (var c = TestDatabaseGuard.connection(); var s = c.createStatement()) {
            s.execute("CREATE SCHEMA " + APP);
        }
        HistoricalJpaFixture.model(APP, true);
        p.add("spring.jpa.properties.hibernate.default_schema", () -> APP);
        p.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }
    @LocalServerPort
    int port;
    @Autowired
    UserRepository users;
    @Autowired
    PasswordEncoder passwords;
    @Autowired
    FarmSetupDatabase db;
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
    final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    JsonNode send(String method, String path, Object body, String token, String key, int expected) throws Exception {
        var b = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(20));
        if (token != null) {
            b.header("Authorization", "Bearer " + token);
        }
        if (key != null) {
            b.header("Idempotency-Key", key);
        }
        if (body != null) {
            b.header("Content-Type", "application/json");
        }
        var response = http.send(
                b.method(method,
                        body == null
                                ? HttpRequest.BodyPublishers.noBody()
                                : HttpRequest.BodyPublishers.ofByteArray(JSON.writeValueAsBytes(body)))
                        .build(),
                HttpResponse.BodyHandlers.ofByteArray());
        assertThat(response.statusCode()).as(method + " " + path).isEqualTo(expected);
        var node = JSON.readTree(response.body());
        var safe = node.deepCopy();
        if (safe instanceof ObjectNode o) {
            o.remove("accessToken");
        }
        TRACE.add(Map.of("method", method, "path", path, "status", response.statusCode(), "response", safe));
        return node;
    }
    @Test
    void actualBackendHttpCreatesRecoversAndScopesNewEmptyFarm() throws Exception {
        var admin = new User();
        admin.setEmail("test-admin-" + UUID.randomUUID() + "@example.invalid");
        admin.setRole(Role.ADMIN);
        admin.setPasswordHash(passwords.encode(PASSWORD));
        users.saveAndFlush(admin);
        String adminToken = send("POST", "/api/auth/login", Map.of("email", admin.getEmail(), "password", PASSWORD),
                null, null, 200).path("accessToken").asString();
        // The real backend has already started without expansion: no startup DDL.
        assertThat(db.jdbc.queryForObject("SELECT count(*) FROM pg_namespace WHERE nspname=?", Long.class, RECEIPTS))
                .isZero();
        long farmCount = db.jdbc.queryForObject("SELECT count(*) FROM " + APP + ".farm", Long.class);
        send("POST", "/api/farms", Map.of("name", "TEST before expansion"), adminToken, UUID.randomUUID().toString(),
                503);
        assertThat(db.jdbc.queryForObject("SELECT count(*) FROM " + APP + ".farm", Long.class)).isEqualTo(farmCount);
        send("POST", "/api/farms", Map.of("name", "TEST legacy before expansion"), adminToken, null, 201);
        try (var c = TestDatabaseGuard.connection();
                var s = c.createStatement();
                var in = FarmSetupHttpSmokeTest.class.getResourceAsStream("/db/farm-setup-expand.sql")) {
            s.execute(new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("__SETUP_SCHEMA__", RECEIPTS)
                    .replace("__RUNTIME_ROLE__", System.getenv("IOTLAB_TEST_DB_USERNAME")));
        }
        String farmKey = UUID.randomUUID().toString();
        var body = Map.of("name", "TEST Farm HTTP");
        var farm = send("POST", "/api/farms", body, adminToken, farmKey, 201);
        long farmId = farm.path("id").asLong();
        assertThat(send("POST", "/api/farms", body, adminToken, farmKey, 200)).isEqualTo(farm);
        assertThat(send("GET", "/api/admin/setup-operations/" + farmKey, null, adminToken, null, 200).path("resource"))
                .isEqualTo(farm);
        assertThat(send("GET", "/api/farms/" + farmId, null, adminToken, null, 200).path("zoneIds").size()).isZero();
        send("POST", "/api/farms", Map.of("name", "TEST\0bad"), adminToken, UUID.randomUUID().toString(), 400);
        String email = "test-owner-" + UUID.randomUUID() + "@example.invalid", ownerKey = UUID.randomUUID().toString();
        var ownerBody = Map.of("email", email, "initialPassword", PASSWORD, "farmId", farmId);
        var owner = send("POST", "/api/admin/owners", ownerBody, adminToken, ownerKey, 201);
        assertThat(send("POST", "/api/admin/owners", ownerBody, adminToken, ownerKey, 200)).isEqualTo(owner);
        var saved = users.findByEmail(email).orElseThrow();
        assertThat(saved.getFarmId()).isEqualTo(farmId);
        assertThat(passwords.matches(PASSWORD, saved.getPasswordHash())).isTrue();
        String token = send("POST", "/api/auth/login", Map.of("email", email, "password", PASSWORD), null, null, 200)
                .path("accessToken").asString();
        assertThat(send("GET", "/api/auth/me", null, token, null, 200).path("farmId").asLong()).isEqualTo(farmId);
        assertThat(send("GET", "/api/overview", null, token, null, 200).path("zones").size()).isZero();
        send("GET", "/api/farms/" + farmId, null, token, null, 403);
        send("GET", "/api/admin/setup-operations/" + farmKey, null, token, null, 403);
        send("GET", "/api/farms/" + farmId, null, null, null, 401);
        assertThat(db.jdbc.queryForObject("SELECT count(*) FROM " + db.receipts(), Long.class)).isEqualTo(2);
        Mockito.verifyNoInteractions(notifications, chat, vectors, qdrant);
    }
    @AfterAll
    static void evidence() throws Exception {
        Path path = Path.of("target/farm-setup-http-smoke.json");
        Files.writeString(path,
                JSON.writerWithDefaultPrettyPrinter()
                        .writeValueAsString(Map.of("target", "loopback embedded backend", "applicationSchema", APP,
                                "receiptSchema", RECEIPTS, "requests", TRACE, "tokensPersisted", false,
                                "fixturesRetained", true)),
                StandardCharsets.UTF_8);
    }
}
