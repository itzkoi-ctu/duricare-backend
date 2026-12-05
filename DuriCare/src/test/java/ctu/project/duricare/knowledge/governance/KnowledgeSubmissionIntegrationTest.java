package ctu.project.duricare.knowledge.governance;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import io.qdrant.client.QdrantClient;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.repository.FarmRepository;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.knowledge.governance.repository.KnowledgeChunkRepository;
import ctu.project.duricare.notification.service.NotificationSender;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;
import ctu.project.duricare.weather.service.WeatherService;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.matches;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.profiles.active=local", "jwt.allow-ephemeral-key=true", "admin.seed-enabled=false",
        "knowledge.ingest-on-startup=false", "iotlab.enabled=false",
        "spring.ai.vectorstore.qdrant.initialize-schema=false", "spring.security.user.password=TEST-unused",
        "jwt.secret=", "mqtt.broker-url=tcp://localhost:1884", "mqtt.username=TEST", "mqtt.password=TEST",
        "mqtt.topic-filter=durian/+/sensors", "notification.telegram.bot-token=TEST",
        "notification.telegram.chat-id=TEST", "spring.ai.google.genai.api-key=TEST-placeholder",
        "spring.ai.google.genai.embedding.api-key=TEST-placeholder", "spring.ai.deepseek.api-key=TEST-placeholder",
        "spring.ai.vectorstore.qdrant.api-key=TEST-placeholder"})
@IsolatedDatabaseTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class KnowledgeSubmissionIntegrationTest {
    // Explicit historical schema fixture only; guarded disposable datasource.
    static final String SCHEMA = "test_gov002_a_" + UUID.randomUUID().toString().replace("-", "");
    static final JsonMapper JSON = JsonMapper.builder().build();
    static final List<Map<String, Object>> EVIDENCE = Collections.synchronizedList(new ArrayList<>());
    static final Path OUT = Path.of("target/gov-002/package-a-http");

    static String sql(String file) throws Exception {
        return new String(
                Objects.requireNonNull(KnowledgeSubmissionIntegrationTest.class.getResourceAsStream("/db/" + file))
                        .readAllBytes(),
                StandardCharsets.UTF_8).replace("__SCHEMA__", SCHEMA);
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) throws Exception {
        GovernanceHttpFixture.createModel(SCHEMA);
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> SCHEMA);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @Value("${local.server.port}")
    int port;
    @Autowired
    UserRepository users;
    @Autowired
    FarmRepository farms;
    @Autowired
    JwtService jwt;
    @Autowired
    JdbcTemplate jdbc;
    @MockitoSpyBean
    KnowledgeChunkRepository chunkWrites;
    @MockitoBean(name = "knowledgeGovernanceClock")
    Clock clock;
    @MockitoBean(name = "mqttClient")
    MqttClient mqtt;
    @MockitoBean
    NotificationSender notifications;
    @MockitoBean
    AgentChatService chat;
    @MockitoBean
    WeatherService weather;
    @MockitoBean
    VectorStore vectorStore;
    @MockitoBean
    QdrantClient qdrant;
    final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    User admin;
    String adminToken, ownerToken, aToken, bToken, pendingToken;
    JsonNode aProfile, pendingProfile;

    @BeforeEach
    void fixtures() throws Exception {
        when(clock.instant()).thenReturn(Instant.parse("2026-10-18T00:00:00Z"));
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        admin = account(Role.ADMIN, null);
        adminToken = jwt.generateAccessToken(admin);
        var farm = farms.saveAndFlush(Farm.builder().name("TEST-KNOWLEDGE").build());
        ownerToken = jwt.generateAccessToken(account(Role.OWNER, farm));
        aProfile = expert(true);
        aToken = token(aProfile);
        bToken = token(expert(true));
        pendingProfile = expert(false);
        pendingToken = token(pendingProfile);
    }

    User account(Role role, Farm farm) {
        var user = new User();
        user.setRole(role);
        user.setFarm(farm);
        user.setEmail("test-knowledge-" + UUID.randomUUID() + "@example.invalid");
        user.setPasswordHash("TEST-unused-hash");
        return users.saveAndFlush(user);
    }

    JsonNode expert(boolean verified) throws Exception {
        var created = expect("POST", "/api/admin/experts",
                Map.of("email", "test-knowledge-" + UUID.randomUUID() + "@example.invalid", "initialPassword",
                        UUID.randomUUID().toString(), "fullName", "TEST-Expert", "specialties", "TEST-workflow"),
                adminToken, 201);
        return verified ? transition(created, "verify") : created;
    }

    JsonNode transition(JsonNode p, String operation) throws Exception {
        return expect("POST", "/api/admin/experts/" + p.path("id").asLong() + "/" + operation,
                Map.of("version", p.path("version").asLong(), "reason", "TEST-isolated fixture"), adminToken, 200);
    }

    String token(JsonNode p) {
        return jwt.generateAccessToken(users.findById(p.path("userId").asLong()).orElseThrow());
    }

    ObjectNode body() {
        var result = JSON.createObjectNode();
        var m = result.putObject("metadata");
        m.put("authors", "TEST author");
        m.put("evidenceReference", "TEST synthetic evidence");
        m.put("provenanceNotes", "TEST fixture only");
        m.put("title", "TEST — Nguồn tổng hợp");
        m.put("sourceType", "OTHER");
        m.put("proposedTier", "UNKNOWN");
        var c = result.putArray("chunks").addObject();
        c.put("title", "TEST — Đoạn 1");
        c.put("topic", "GENERAL");
        c.putNull("stage");
        c.put("content", "TEST content");
        c.put("originalExcerpt", "TEST excerpt");
        c.put("locator", "TEST section 1");
        return result;
    }

    ObjectNode saving(JsonNode created) {
        var r = created.path("revision");
        var b = JSON.createObjectNode();
        b.put("version", r.path("version").asLong());
        b.set("metadata", r.path("metadata").deepCopy());
        var c = r.path("chunks").get(0);
        var array = b.putArray("chunks");
        var input = array.addObject();
        for (String key : List.of("chunkId", "title", "topic", "stage", "content", "originalExcerpt", "locator",
                "applicabilityNotes", "measurementNotes")) {
            input.set(key, c.path(key));
        }
        return b;
    }

    HttpResponse<String> request(String method, String path, Object body, String token) throws Exception {
        String payload = body == null ? null : JSON.writeValueAsString(body);
        var builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(30));
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        if (payload != null) {
            builder.header("Content-Type", "application/json");
        }
        var response = http.send(builder.method(method,
                payload == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(payload))
                .build(), HttpResponse.BodyHandlers.ofString());
        Object safe = JSON.readTree(response.body().isBlank() ? "null" : response.body());
        EVIDENCE.add(Map.of("method", method, "path", path, "status", response.statusCode(), "response", safe));
        return response;
    }

    JsonNode expect(String method, String path, Object body, String token, int status) throws Exception {
        var response = request(method, path, body, token);
        assertThat(response.statusCode()).as("%s %s: %s", method, path, response.body()).isEqualTo(status);
        return JSON.readTree(response.body());
    }

    String revPath(JsonNode c) {
        return "/api/knowledge/revisions/" + c.path("revision").path("id").asText();
    }

    String sourcePath(JsonNode c) {
        return "/api/knowledge/sources/" + c.path("source").path("id").asText();
    }

    long count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA + "." + table, Long.class);
    }

    JsonNode create() throws Exception {
        return expect("POST", "/api/knowledge/sources", body(), aToken, 201);
    }

    JsonNode submit(JsonNode c) throws Exception {
        return expect("POST", revPath(c) + "/submit", Map.of("version", c.path("revision").path("version").asLong()),
                aToken, 200);
    }

    @Test
    void K10_incompleteDraftSavesButSubmissionReturnsFieldErrorsWithoutMutation() throws Exception {
        for (var field : List.of("locator", "originalExcerpt", "content", "authors", "evidenceReference",
                "provenanceNotes", "chunks")) {
            var payload = body();
            if (field.equals("chunks")) {
                payload.putArray("chunks");
            } else if (List.of("authors", "evidenceReference", "provenanceNotes").contains(field)) {
                ((ObjectNode) payload.path("metadata")).put(field, "");
            } else {
                ((ObjectNode) payload.path("chunks").get(0)).put(field, "");
            }
            var c = expect("POST", "/api/knowledge/sources", payload, aToken, 201);
            var response = expect("POST", revPath(c) + "/submit", Map.of("version", 0), aToken, 400);
            assertThat(response.path("fieldErrors").toString()).contains(field);
            assertThat(expect("GET", revPath(c), null, aToken, 200).path("status").asText()).isEqualTo("DRAFT");
            assertThat(expect("GET", sourcePath(c) + "/history", null, aToken, 200).path("totalElements").asLong())
                    .isEqualTo(1);
        }
    }

    @Test
    void K11_submissionPinsSnapshotActorClockAndPolicy() throws Exception {
        var c = create();
        var r = submit(c);
        assertThat(r.path("status").asText()).isEqualTo("SUBMITTED");
        assertThat(r.path("submittedAt").asText()).isEqualTo("2026-10-18T00:00:00Z");
        assertThat(r.path("tierPolicyVersion").asText()).isEqualTo("DURI-1B-v1");
        assertThat(jdbc.queryForObject("SELECT submitted_by FROM " + SCHEMA + ".knowledge_source_revision WHERE id=?",
                Long.class, UUID.fromString(r.path("id").asText()))).isEqualTo(aProfile.path("userId").asLong());
    }

    @Test
    void K12_submittedContentImmutableThroughHttpAndSql() throws Exception {
        var c = create();
        var r = submit(c);
        var save = saving(c);
        save.put("version", r.path("version").asLong());
        expect("PUT", revPath(c), save, aToken, 409);
        assertThatThrownBy(
                () -> jdbc.update("UPDATE " + SCHEMA + ".knowledge_source_revision SET metadata='{}'::jsonb WHERE id=?",
                        UUID.fromString(r.path("id").asText())))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE " + SCHEMA + ".knowledge_chunk_revision SET content='tampered' WHERE revision_id=?",
                UUID.fromString(r.path("id").asText()))).isInstanceOf(DataAccessException.class);
        assertThat(expect("GET", revPath(c), null, aToken, 200)).isEqualTo(r);
    }

    @Test
    void K13_withdrawRetainsSnapshotAndAtomicAudit() throws Exception {
        var c = create();
        var r = submit(c);
        var w = expect("POST", revPath(c) + "/withdraw",
                Map.of("version", r.path("version").asLong(), "reason", "TEST withdrawal"), aToken, 200);
        assertThat(w.path("status").asText()).isEqualTo("WITHDRAWN");
        assertThat(w.path("metadata")).isEqualTo(r.path("metadata"));
        assertThat(expect("GET", sourcePath(c) + "/history", null, aToken, 200).path("totalElements").asLong())
                .isEqualTo(3);
    }

    @Test
    void K14_clonePreservesLogicalChunksAndHistory() throws Exception {
        var c = create();
        var r = submit(c);
        var w = expect("POST", revPath(c) + "/withdraw",
                Map.of("version", r.path("version").asLong(), "reason", "TEST withdraw"), aToken, 200);
        var next = expect("POST", sourcePath(c) + "/revisions",
                Map.of("baseRevisionId", w.path("id").asText(), "baseVersion", w.path("version").asLong()), aToken,
                201);
        assertThat(next.path("revisionNumber").asInt()).isEqualTo(2);
        assertThat(next.path("status").asText()).isEqualTo("DRAFT");
        assertThat(next.path("chunks")).isEqualTo(w.path("chunks"));
        assertThat(next.path("decision").isNull()).isTrue();
        assertThat(expect("GET", revPath(c), null, aToken, 200)).isEqualTo(w);
        assertThat(expect("GET", sourcePath(c) + "/revisions", null, aToken, 200).path("totalElements").asLong())
                .isEqualTo(2);
    }

    @Test
    void K15_concurrentClonesOneWinsAndOneConflicts() throws Exception {
        var c = create();
        var r = submit(c);
        var w = expect("POST", revPath(c) + "/withdraw",
                Map.of("version", r.path("version").asLong(), "reason", "TEST withdraw"), aToken, 200);
        var payload = Map.of("baseRevisionId", w.path("id").asText(), "baseVersion", w.path("version").asLong());
        var executor = Executors.newFixedThreadPool(2);
        try {
            var f1 = executor.submit(() -> request("POST", sourcePath(c) + "/revisions", payload, aToken).statusCode());
            var f2 = executor.submit(() -> request("POST", sourcePath(c) + "/revisions", payload, aToken).statusCode());
            assertThat(List.of(f1.get(30, TimeUnit.SECONDS), f2.get(30, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(201, 409);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void K16_repeatedOrStaleSubmissionDoesNotDuplicateAudit() throws Exception {
        var c = create();
        var r = submit(c);
        expect("POST", revPath(c) + "/submit", Map.of("version", 0), aToken, 409);
        expect("POST", revPath(c) + "/submit", Map.of("version", r.path("version").asLong()), aToken, 409);
        expect("POST", revPath(c) + "/withdraw", Map.of("version", 0, "reason", "TEST"), aToken, 409);
        assertThat(expect("GET", sourcePath(c) + "/history", null, aToken, 200).path("totalElements").asLong())
                .isEqualTo(2);
        verifyNoInteractions(chat, vectorStore, qdrant, notifications);
    }

    @AfterAll
    static void cleanup() throws Exception {
        Files.createDirectories(OUT);
        Files.writeString(OUT.resolve("http-evidence.json"),
                JSON.writerWithDefaultPrettyPrinter().writeValueAsString(EVIDENCE));
        try (var db = TestDatabaseGuard.connection(); var s = db.createStatement()) {
            if (!SCHEMA.matches("test_gov002_a_[a-f0-9]{32}")) {
                throw new IllegalStateException("Unsafe schema");
            }
            s.execute("DROP SCHEMA " + SCHEMA + " CASCADE");
        }
        Files.writeString(OUT.resolve("cleanup.txt"), "Dropped only " + SCHEMA
                + " from the separate local test database; development/shared DB unchanged.\n");
    }
}
