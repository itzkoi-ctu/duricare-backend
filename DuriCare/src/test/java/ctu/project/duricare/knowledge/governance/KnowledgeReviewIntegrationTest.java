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
import java.util.concurrent.CountDownLatch;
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
class KnowledgeReviewIntegrationTest {
    // Explicit historical schema fixture only; guarded disposable datasource.
    static final String SCHEMA = "test_gov002_b_" + UUID.randomUUID().toString().replace("-", "");
    static final JsonMapper JSON = JsonMapper.builder().build();
    static final List<Map<String, Object>> EVIDENCE = Collections.synchronizedList(new ArrayList<>());
    static final Path OUT = Path.of("target/gov-002/package-b-http");

    static String sql(String file) throws Exception {
        return new String(Objects
                .requireNonNull(KnowledgeReviewIntegrationTest.class.getResourceAsStream("/db/" + file)).readAllBytes(),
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
    JsonNode aProfile, pendingProfile, bProfile;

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
        bProfile = expert(true);
        bToken = token(bProfile);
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

    String adminRevision(JsonNode r) {
        return "/api/admin/knowledge/revisions/" + r.path("id").asText();
    }

    JsonNode assign(JsonNode r, JsonNode reviewer) throws Exception {
        return expect("POST", adminRevision(r) + "/assign", Map.of("version", r.path("version").asLong(),
                "reviewerUserId", reviewer.path("userId").asLong(), "reason", "TEST assignment"), adminToken, 201);
    }

    String review(JsonNode a) {
        return "/api/knowledge/reviews/" + a.path("id").asText();
    }

    @Test
    void K17_assignmentAndAdminQueueCommitAtomically() throws Exception {
        var c = create();
        var r = submit(c);
        var a = assign(r, bProfile);
        assertThat(a.path("status").asText()).isEqualTo("ACTIVE");
        assertThat(a.path("revision").path("status").asText()).isEqualTo("IN_REVIEW");
        assertThat(a.path("revision").path("activeAssignment").path("id").asText()).isEqualTo(a.path("id").asText());
        assertThat(expect("GET", sourcePath(c) + "/history", null, aToken, 200).path("totalElements").asLong())
                .isEqualTo(3);
        expect("GET", "/api/admin/knowledge/submissions?status=DRAFT", null, adminToken, 400);
        expect("GET", "/api/admin/knowledge/submissions", null, aToken, 403);
    }

    @Test
    void K18_invalidCandidatesHaveSameGenericErrorAndNoAssignment() throws Exception {
        var c = create();
        var r = submit(c);
        var suspended = expert(true);
        transition(suspended, "suspend");
        var disabled = expert(true);
        jdbc.update("UPDATE " + SCHEMA + ".app_user SET enabled=false WHERE id=?", disabled.path("userId").asLong());
        var invalid = List.of(aProfile.path("userId").asLong(), pendingProfile.path("userId").asLong(), admin.getId(),
                Long.MAX_VALUE, suspended.path("userId").asLong(), disabled.path("userId").asLong());
        for (long id : invalid) {
            var error = expect("POST", adminRevision(r) + "/assign",
                    Map.of("version", r.path("version").asLong(), "reviewerUserId", id, "reason", "TEST"), adminToken,
                    400);
            assertThat(error.path("code").asText()).isEqualTo("invalid_reviewer");
            assertThat(error.toString()).doesNotContain("email", "password", "SUSPENDED");
        }
        var candidates = expect("GET", adminRevision(r) + "/reviewer-candidates?size=100", null, adminToken, 200);
        assertThat(candidates.toString()).doesNotContain("email", "passwordHash");
        for (var x : candidates.path("content")) {
            assertThat(invalid).doesNotContain(x.path("userId").asLong());
        }
        long expected = jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA + ".expert_profile p JOIN " + SCHEMA
                + ".app_user u ON u.id=p.user_id WHERE u.enabled AND u.role='EXPERT' AND u.farm_id IS NULL AND p.verification_status='VERIFIED' AND u.id<>?",
                Long.class, aProfile.path("userId").asLong());
        assertThat(candidates.path("totalElements").asLong()).isEqualTo(expected);
        assertThat(expect("GET", revPath(c), null, aToken, 200).path("status").asText()).isEqualTo("SUBMITTED");
    }

    @Test
    void K19_assignedSnapshotDoesNotExposeSourceHistoryOrLatestPointer() throws Exception {
        var c = create();
        var a = assign(submit(c), bProfile);
        var snapshot = expect("GET", review(a), null, bToken, 200);
        assertThat(snapshot.path("revision").path("metadata")).isEqualTo(c.path("revision").path("metadata"));
        assertThat(snapshot.toString()).doesNotContain("latestRevisionId", "revisions", "ownerDisplayName");
        expect("GET", sourcePath(c), null, bToken, 404);
        expect("GET", sourcePath(c) + "/history", null, bToken, 404);
        expect("GET", revPath(c), null, bToken, 404);
    }

    @Test
    void K20_unassignedReviewerHasEmptyQueueAndPrivateNotFound() throws Exception {
        var c = create();
        var a = assign(submit(c), bProfile);
        var other = token(expert(true));
        assertThat(expect("GET", "/api/knowledge/reviews/assigned", null, other, 200).path("totalElements").asLong())
                .isZero();
        expect("GET", review(a), null, other, 404);
        expect("GET", review(a), null, pendingToken, 403);
    }

    @Test
    void K21_reassignmentRevokesOldAccessAndPreservesHistory() throws Exception {
        var c = create();
        var a = assign(submit(c), bProfile);
        var next = expert(true);
        var payload = Map.of("version", a.path("revision").path("version").asLong(), "activeAssignmentId",
                a.path("id").asText(), "reviewerUserId", next.path("userId").asLong(), "reason", "TEST reassignment");
        var n = expect("POST", adminRevision(a.path("revision")) + "/reassign", payload, adminToken, 201);
        expect("GET", review(a), null, bToken, 404);
        expect("GET", review(n), null, token(next), 200);
        assertThat(n.path("replacesAssignmentId").asText()).isEqualTo(a.path("id").asText());
        assertThat(jdbc.queryForObject("SELECT status FROM " + SCHEMA + ".knowledge_review_assignment WHERE id=?",
                String.class, UUID.fromString(a.path("id").asText()))).isEqualTo("REPLACED");
    }

    @Test
    void K22_competingAssignmentsOneSuccessOneConflict() throws Exception {
        var c = create();
        var r = submit(c);
        var payload = Map.of("version", r.path("version").asLong(), "reviewerUserId", bProfile.path("userId").asLong(),
                "reason", "TEST race");
        var e = Executors.newFixedThreadPool(2);
        try {
            var f = e.submit(() -> request("POST", adminRevision(r) + "/assign", payload, adminToken).statusCode());
            var g = e.submit(() -> request("POST", adminRevision(r) + "/assign", payload, adminToken).statusCode());
            assertThat(List.of(f.get(30, TimeUnit.SECONDS), g.get(30, TimeUnit.SECONDS))).containsExactlyInAnyOrder(201,
                    409);
        } finally {
            e.shutdownNow();
        }
    }

    @Test
    void K23_withdrawInReviewCancelsAssignmentAndRevokesAccess() throws Exception {
        var c = create();
        var a = assign(submit(c), bProfile);
        var r = a.path("revision");
        var w = expect("POST", revPath(c) + "/withdraw",
                Map.of("version", r.path("version").asLong(), "reason", "TEST cancellation"), aToken, 200);
        assertThat(w.path("status").asText()).isEqualTo("WITHDRAWN");
        expect("GET", review(a), null, bToken, 404);
        assertThat(jdbc.queryForObject("SELECT status FROM " + SCHEMA + ".knowledge_review_assignment WHERE id=?",
                String.class, UUID.fromString(a.path("id").asText()))).isEqualTo("CANCELLED");
    }

    @Test
    void K24_suspendedReviewerBlockedWhileAdminCanReassign() throws Exception {
        var c = create();
        var a = assign(submit(c), bProfile);
        transition(bProfile, "suspend");
        expect("GET", "/api/knowledge/reviews/assigned", null, bToken, 403);
        expect("GET", review(a), null, bToken, 403);
        expect("GET", review(a), null, adminToken, 200);
        verifyNoInteractions(chat, vectorStore, qdrant, notifications);
    }

    @Test
    void K22_competingReassignmentsOneWinsAndAdvancesExactlyOneVersion() throws Exception {
        var a = assign(submit(create()), bProfile);
        var r = a.path("revision");
        var first = expert(true);
        var second = expert(true);
        var e = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var f = e.submit(() -> {
                start.await();
                return request("POST", adminRevision(r) + "/reassign",
                        Map.of("version", r.path("version").asLong(), "activeAssignmentId", a.path("id").asText(),
                                "reviewerUserId", first.path("userId").asLong(), "reason", "TEST one"),
                        adminToken).statusCode();
            });
            var g = e.submit(() -> {
                start.await();
                return request("POST", adminRevision(r) + "/reassign",
                        Map.of("version", r.path("version").asLong(), "activeAssignmentId", a.path("id").asText(),
                                "reviewerUserId", second.path("userId").asLong(), "reason", "TEST two"),
                        adminToken).statusCode();
            });
            start.countDown();
            assertThat(List.of(f.get(30, TimeUnit.SECONDS), g.get(30, TimeUnit.SECONDS))).containsExactlyInAnyOrder(201,
                    409);
            var now = expect("GET", "/api/knowledge/revisions/" + r.path("id").asText(), null, aToken, 200);
            assertThat(now.path("version").asLong()).isEqualTo(r.path("version").asLong() + 1);
        } finally {
            e.shutdownNow();
        }
    }

    @AfterAll
    static void cleanup() throws Exception {
        Files.createDirectories(OUT);
        Files.writeString(OUT.resolve("http-evidence.json"),
                JSON.writerWithDefaultPrettyPrinter().writeValueAsString(EVIDENCE));
        try (var db = TestDatabaseGuard.connection(); var s = db.createStatement()) {
            if (!SCHEMA.matches("test_gov002_b_[a-f0-9]{32}")) {
                throw new IllegalStateException("Unsafe schema");
            }
            s.execute("DROP SCHEMA " + SCHEMA + " CASCADE");
        }
        Files.writeString(OUT.resolve("cleanup.txt"), "Dropped only " + SCHEMA
                + " from the separate local test database; development/shared DB unchanged.\n");
    }
}
