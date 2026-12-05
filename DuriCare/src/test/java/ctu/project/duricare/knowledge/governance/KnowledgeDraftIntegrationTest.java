package ctu.project.duricare.knowledge.governance;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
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
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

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
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.repository.FarmRepository;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.knowledge.governance.controller.GovernanceHttpAdvice;
import ctu.project.duricare.knowledge.governance.entity.KnowledgeChunkRevision;
import ctu.project.duricare.knowledge.governance.repository.KnowledgeChunkRepository;
import ctu.project.duricare.notification.service.NotificationSender;
import ctu.project.duricare.testing.HistoricalJpaFixture;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;
import ctu.project.duricare.weather.service.WeatherService;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.matches;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.reset;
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
class KnowledgeDraftIntegrationTest {
    // Explicit historical schema fixture only; guarded disposable datasource.
    static final String SCHEMA = "test_knowledge_" + UUID.randomUUID().toString().replace("-", "");
    static final JsonMapper JSON = JsonMapper.builder().build();
    static final List<Map<String, Object>> EVIDENCE = Collections.synchronizedList(new ArrayList<>());
    static final Path OUT = Path.of("verification/knowledge-phase1b1");

    static String sql(String file) throws Exception {
        return new String(Objects.requireNonNull(KnowledgeDraftIntegrationTest.class.getResourceAsStream("/db/" + file))
                .readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n").replace("__SCHEMA__", SCHEMA);
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) throws Exception {
        try (var db = TestDatabaseGuard.connection(); var s = db.createStatement()) {
            s.execute("CREATE SCHEMA " + SCHEMA);
            s.execute("CREATE TABLE " + SCHEMA
                    + ".app_user(id bigint generated by default as identity primary key,email varchar(254) not null unique,password_hash varchar(100) not null,role varchar(16) not null,farm_id bigint,created_at timestamptz not null,enabled boolean not null default true)");
            s.execute(sql("expert-phase1a.sql"));
            s.execute(sql("knowledge-phase1b1.sql"));
            s.execute(sql("knowledge-phase1b1.sql"));
        }
        HistoricalJpaFixture.model(SCHEMA, false);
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
        m.put("title", "TEST — Nguồn tổng hợp");
        m.put("sourceType", "OTHER");
        m.put("proposedTier", "UNKNOWN");
        var c = result.putArray("chunks").addObject();
        c.put("title", "TEST — Đoạn 1");
        c.put("topic", "GENERAL");
        c.putNull("stage");
        c.put("content", "");
        c.put("originalExcerpt", "");
        c.put("locator", "");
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

    @Test
    void K01_adminAndVerifiedCreateAtomicDraftsWithRealRowsAndAudit() throws Exception {
        for (String token : List.of(adminToken, aToken)) {
            var response = request("POST", "/api/knowledge/sources", body(), token);
            assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
            var c = JSON.readTree(response.body());
            assertThat(response.headers().firstValue("location")).contains(sourcePath(c));
            var r = c.path("revision");
            assertThat(r.path("status").asText()).isEqualTo("DRAFT");
            assertThat(r.path("createdAt").asText()).isEqualTo("2026-10-18T00:00:00Z");
            assertThat(r.path("metadata").path("proposedTier").asText()).isEqualTo("UNKNOWN");
            assertThat(r.path("decision").isNull()).isTrue();
            var id = UUID.fromString(r.path("id").asText());
            assertThat(jdbc.queryForObject(
                    "SELECT metadata->>'title' FROM " + SCHEMA + ".knowledge_source_revision WHERE id=?", String.class,
                    id)).isEqualTo(r.path("metadata").path("title").asText());
            var history = expect("GET", sourcePath(c) + "/history", null, token, 200);
            assertThat(history.path("totalElements").asLong()).isEqualTo(1);
            assertThat(history.path("content").get(0).path("actorUserId").asLong())
                    .isEqualTo(c.path("source").path("ownerUserId").asLong());
        }
        verifyNoInteractions(chat, vectorStore, qdrant, notifications);
    }

    @Test
    void K02_unauthorizedStatusesCannotWriteButSuspendedOwnerCanReadExistingDraft() throws Exception {
        var c = expect("POST", "/api/knowledge/sources", body(), aToken, 201);
        expect("POST", "/api/knowledge/sources", body(), null, 401);
        for (String token : List.of(ownerToken, pendingToken)) {
            expect("POST", "/api/knowledge/sources", body(), token, 403);
            expect("PUT", revPath(c), saving(c), token, 403);
        }
        transition(aProfile, "suspend");
        expect("POST", "/api/knowledge/sources", body(), aToken, 403);
        expect("PUT", revPath(c), saving(c), aToken, 403);
        expect("GET", sourcePath(c), null, aToken, 200);
        expect("GET", sourcePath(c) + "/history", null, aToken, 200);
        expect("GET", revPath(c), null, aToken, 200);
        expect("GET", "/api/knowledge/sources", null, ownerToken, 403);
        // Historical contribution fixture: PENDING also keeps own-source reads, but never draft writes.
        jdbc.update("UPDATE " + SCHEMA + ".expert_profile SET verification_status='PENDING' WHERE user_id=?",
                aProfile.path("userId").asLong());
        expect("GET", sourcePath(c), null, aToken, 200);
        expect("POST", "/api/knowledge/sources", body(), aToken, 403);
        expect("PUT", revPath(c), saving(c), aToken, 403);
    }

    @Test
    void K03_otherExpertCannotReadWriteHistoryOrCountPrivateDraft() throws Exception {
        var c = expect("POST", "/api/knowledge/sources", body(), aToken, 201);
        for (String path : List.of(sourcePath(c), revPath(c), sourcePath(c) + "/history")) {
            expect("GET", path, null, bToken, 404);
        }
        expect("PUT", revPath(c), saving(c), bToken, 404);
        var page = expect("GET", "/api/knowledge/sources", null, bToken, 200);
        assertThat(page.path("totalElements").asLong()).isZero();
        assertThat(page.path("content").isEmpty()).isTrue();
    }

    @Test
    void K04_adminCanReadButCannotEditAnotherContributorsDraft() throws Exception {
        var c = expect("POST", "/api/knowledge/sources", body(), aToken, 201);
        expect("GET", sourcePath(c), null, adminToken, 200);
        expect("GET", revPath(c), null, adminToken, 200);
        expect("GET", sourcePath(c) + "/history", null, adminToken, 200);
        expect("PUT", revPath(c), saving(c), adminToken, 403);
    }

    @Test
    void K05_validationRejectsEnumsLimitsDuplicateAndForeignChunkIdsWithoutPartialSave() throws Exception {
        var c = expect("POST", "/api/knowledge/sources", body(), aToken, 201);
        long originalAudits = count("knowledge_audit_event");
        var invalid = saving(c);
        ((ObjectNode) invalid.path("metadata")).put("sourceType", "INVALID");
        expect("PUT", revPath(c), invalid, aToken, 400);
        invalid = saving(c);
        ((ObjectNode) invalid.path("metadata")).put("year", 2027);
        expect("PUT", revPath(c), invalid, aToken, 400);
        invalid = saving(c);
        ((ObjectNode) invalid.path("chunks").get(0)).put("content", "X".repeat(8001));
        expect("PUT", revPath(c), invalid, aToken, 400);
        invalid = saving(c);
        ((ArrayNode) invalid.path("chunks")).add(invalid.path("chunks").get(0).deepCopy());
        expect("PUT", revPath(c), invalid, aToken, 400);
        var foreign = expect("POST", "/api/knowledge/sources", body(), aToken, 201);
        invalid = saving(c);
        ((ObjectNode) invalid.path("chunks").get(0)).put("chunkId",
                foreign.path("revision").path("chunks").get(0).path("chunkId").asText());
        expect("PUT", revPath(c), invalid, aToken, 400);
        invalid = saving(c);
        ((ObjectNode) invalid.path("chunks").get(0)).remove("stage");
        expect("PUT", revPath(c), invalid, aToken, 400);
        var fresh = expect("GET", revPath(c), null, aToken, 200);
        assertThat(fresh.path("version").asLong()).isEqualTo(c.path("revision").path("version").asLong());
        assertThat(count("knowledge_audit_event")).isEqualTo(originalAudits + 1); // Only foreign-source creation.
    }

    @Test
    void K06_lateChunkFailureRollsBackSourceRevisionAndAudit() throws Exception {
        long sourceCount = count("knowledge_source"), revisionCount = count("knowledge_source_revision"),
                auditCount = count("knowledge_audit_event");
        // Inject after DTO validation; exercise the real PostgreSQL position CHECK without
        // adding an unreviewed trigger that the readiness contract must reject.
        var databaseRejections = new AtomicInteger();
        doAnswer(invocation -> {
            Iterable<KnowledgeChunkRevision> input = invocation.getArgument(0);
            for (var chunk : input) {
                if ("TEST-FAIL-CHUNK".equals(chunk.getTitle())) {
                    chunk.setPosition(20);
                }
            }
            // Spring Data is an interface proxy; retain the spy's original delegate.
            try {
                return mockingDetails(chunkWrites).getMockCreationSettings().getDefaultAnswer().answer(invocation);
            } catch (Throwable failure) {
                for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                    if (cause instanceof SQLException sqlFailure && "23514".equals(sqlFailure.getSQLState())) {
                        databaseRejections.incrementAndGet();
                        break;
                    }
                }
                throw failure;
            }
        }).when(chunkWrites).saveAllAndFlush(any());
        try {
            var b = body();
            ((ObjectNode) b.path("chunks").get(0)).put("title", "TEST-FAIL-CHUNK");
            expect("POST", "/api/knowledge/sources", b, aToken, 500);
            assertThat(count("knowledge_source")).isEqualTo(sourceCount);
            assertThat(count("knowledge_source_revision")).isEqualTo(revisionCount);
            assertThat(count("knowledge_audit_event")).isEqualTo(auditCount);
            var c = expect("POST", "/api/knowledge/sources", body(), aToken, 201);
            var invalid = saving(c);
            ((ObjectNode) invalid.path("chunks").get(0)).put("title", "TEST-FAIL-CHUNK");
            expect("PUT", revPath(c), invalid, aToken, 500);
            var unchanged = expect("GET", revPath(c), null, aToken, 200);
            assertThat(unchanged).isEqualTo(c.path("revision"));
            assertThat(expect("GET", sourcePath(c) + "/history", null, aToken, 200).path("totalElements").asLong())
                    .isEqualTo(1);
            assertThat(databaseRejections.get()).as("Both failures came from real PostgreSQL CHECK violations")
                    .isEqualTo(2);
        } finally {
            reset(chunkWrites);
        }
    }

    @Test
    void K07_twoConcurrentPutsSameVersionHaveOneWinnerAndOneAudit() throws Exception {
        var c = expect("POST", "/api/knowledge/sources", body(), aToken, 201);
        var left = saving(c);
        ((ObjectNode) left.path("metadata")).put("title", "TEST-left");
        var right = saving(c);
        ((ObjectNode) right.path("metadata")).put("title", "TEST-right");
        var executor = Executors.newFixedThreadPool(2);
        try {
            var results = executor
                    .invokeAll(List.<Callable<Integer>>of(() -> request("PUT", revPath(c), left, aToken).statusCode(),
                            () -> request("PUT", revPath(c), right, aToken).statusCode()));
            assertThat(List.of(results.get(0).get(), results.get(1).get())).containsExactlyInAnyOrder(200, 409);
        } finally {
            executor.shutdownNow();
        }
        var fresh = expect("GET", revPath(c), null, aToken, 200);
        assertThat(fresh.path("metadata").path("title").asText()).isIn("TEST-left", "TEST-right");
        var history = expect("GET", sourcePath(c) + "/history", null, aToken, 200);
        assertThat(history.path("totalElements").asLong()).isEqualTo(2);
        assertThat(fresh.path("version").asLong()).isGreaterThan(c.path("revision").path("version").asLong());
    }

    @Test
    void K08_serverManagedFieldsRejectedAtRootMetadataAndChunkLevel() throws Exception {
        for (String field : List.of("ownerUserId", "status", "assessedTier", "revisionNumber", "reviewerUserId")) {
            var b = body();
            b.put(field, "TEST-forged");
            var error = expect("POST", "/api/knowledge/sources", b, aToken, 400);
            assertThat(error.path("fieldErrors").isArray()).isTrue();
            assertThat(error.toString()).doesNotContain("TEST-forged");
        }
        var b = body();
        ((ObjectNode) b.path("metadata")).put("assessedTier", "A");
        expect("POST", "/api/knowledge/sources", b, aToken, 400);
        b = body();
        ((ObjectNode) b.path("chunks").get(0)).put("ownerUserId", admin.getId());
        expect("POST", "/api/knowledge/sources", b, aToken, 400);
    }

    @Test
    void K09_paginationFiltersAndBoundsUseRepositoryScope() throws Exception {
        expect("POST", "/api/knowledge/sources", body(), aToken, 201);
        expect("POST", "/api/knowledge/sources", body(), aToken, 201);
        expect("POST", "/api/knowledge/sources", body(), bToken, 201);
        var p = expect("GET", "/api/knowledge/sources?page=0&size=1&status=DRAFT", null, aToken, 200);
        assertThat(p.path("totalElements").asLong()).isEqualTo(2);
        assertThat(p.path("totalPages").asInt()).isEqualTo(2);
        assertThat(p.path("content").size()).isEqualTo(1);
        var p2 = expect("GET", "/api/knowledge/sources?page=1&size=1", null, aToken, 200);
        assertThat(p.path("content").get(0).path("id").asText())
                .isNotEqualTo(p2.path("content").get(0).path("id").asText());
        assertThat(expect("GET", "/api/knowledge/sources?status=APPROVED", null, aToken, 200).path("totalElements")
                .asLong()).isZero();
        for (String query : List.of("page=-1", "size=0", "size=101", "status=WRONG", "page=bad")) {
            expect("GET", "/api/knowledge/sources?" + query, null, aToken, 400);
        }
    }

    @Test
    void explicitSqlGuardsAuditSnapshotOwnerAndSameSourceLatest() throws Exception {
        var c = expect("POST", "/api/knowledge/sources", body(), aToken, 201);
        UUID sourceId = UUID.fromString(c.path("source").path("id").asText());
        UUID revisionId = UUID.fromString(c.path("revision").path("id").asText());
        assertThatThrownBy(() -> jdbc.update("UPDATE " + SCHEMA + ".knowledge_source SET owner_user_id=? WHERE id=?",
                admin.getId(), sourceId)).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(
                () -> jdbc.update("DELETE FROM " + SCHEMA + ".knowledge_audit_event WHERE source_id=?", sourceId))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.execute("TRUNCATE " + SCHEMA + ".knowledge_audit_event"))
                .isInstanceOf(DataAccessException.class);
        // Direct fixture transition only: no submit endpoint is implemented in 1B-1.
        jdbc.update("UPDATE " + SCHEMA + ".knowledge_source_revision SET status='SUBMITTED' WHERE id=?", revisionId);
        assertThatThrownBy(() -> jdbc.update("UPDATE " + SCHEMA
                + ".knowledge_source_revision SET metadata=jsonb_set(metadata,'{title}','\"TEST-tampered\"') WHERE id=?",
                revisionId)).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM " + SCHEMA + ".knowledge_chunk_revision WHERE revision_id=?",
                revisionId)).isInstanceOf(DataAccessException.class);
        expect("PUT", revPath(c), saving(c), aToken, 409);
        var foreign = expect("POST", "/api/knowledge/sources", body(), aToken, 201);
        assertThatThrownBy(
                () -> jdbc.update("UPDATE " + SCHEMA + ".knowledge_source SET latest_revision_id=? WHERE id=?",
                        UUID.fromString(foreign.path("revision").path("id").asText()), sourceId))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void bodyLimitRejectsOversizeBeforeParsingAndLeavesNoRows() throws Exception {
        long before = count("knowledge_source");
        var b = body();
        ((ObjectNode) b.path("metadata")).put("title", "X".repeat(GovernanceHttpAdvice.MAX_BYTES + 1));
        expect("POST", "/api/knowledge/sources", b, aToken, 413);
        // Unknown Content-Length: enforce the same limit while reading a streamed body.
        byte[] streamed = JSON.writeValueAsBytes(b);
        var req = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/knowledge/sources"))
                .timeout(Duration.ofSeconds(30)).header("Authorization", "Bearer " + aToken)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(streamed))).build();
        var response = http.send(req, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(413);
        EVIDENCE.add(Map.of("method", "POST", "path", "/api/knowledge/sources", "transfer", "chunked", "status",
                response.statusCode(), "response", JSON.readTree(response.body())));
        assertThat(count("knowledge_source")).isEqualTo(before);
    }

    @Test
    void successfulSaveRetainsLogicalIdsAssignsNewOnesAndCannotResurrectDeletedChunk() throws Exception {
        var c = expect("POST", "/api/knowledge/sources", body(), aToken, 201);
        var update = saving(c);
        ((ObjectNode) update.path("chunks").get(0)).put("content", "TEST updated\nline 2");
        var extra = ((ArrayNode) update.path("chunks")).addObject();
        extra.put("title", "TEST-new");
        extra.put("topic", "IRRIGATION");
        extra.put("stage", "RA_HOA");
        var r = expect("PUT", revPath(c), update, aToken, 200);
        assertThat(r.path("chunks").get(0).path("chunkId"))
                .isEqualTo(c.path("revision").path("chunks").get(0).path("chunkId"));
        assertThat(r.path("chunks").get(1).path("chunkId").asText()).isNotBlank();
        var wrapper = JSON.createObjectNode();
        wrapper.set("revision", r);
        var removed = saving(wrapper);
        removed.putArray("chunks");
        var emptied = expect("PUT", revPath(c), removed, aToken, 200);
        var resurrect = saving(c);
        resurrect.put("version", emptied.path("version").asLong());
        expect("PUT", revPath(c), resurrect, aToken, 400);
        assertThat(expect("GET", revPath(c), null, aToken, 200).path("chunks").isEmpty()).isTrue();
        var history = expect("GET", sourcePath(c) + "/history", null, aToken, 200);
        assertThat(history.path("totalElements").asLong()).isEqualTo(3);
    }

    @Test
    void schemaUpgradeAfterHibernateIsRepeatableAndPrivacyGuardsRemainActive() throws Exception {
        var c = expect("POST", "/api/knowledge/sources", body(), aToken, 201);
        long before = count("knowledge_source");
        try (var db = TestDatabaseGuard.connection(); var s = db.createStatement()) {
            s.execute(sql("knowledge-phase1b1.sql"));
            s.execute(sql("knowledge-phase1b1.sql"));
        }
        assertThat(count("knowledge_source")).isEqualTo(before);
        expect("GET", sourcePath(c), null, aToken, 200);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=? AND c.relname LIKE 'knowledge_%' AND c.relrowsecurity",
                Integer.class, SCHEMA)).isEqualTo(4);
        assertThatThrownBy(() -> jdbc.execute("TRUNCATE " + SCHEMA + ".knowledge_chunk_revision"))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.execute("UPDATE " + SCHEMA + ".knowledge_audit_event SET action='TEST-tampered'"))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void missingExplicitSchemaProtectionsFailClosedWithoutBreakingExpertProfileApi() throws Exception {
        long before = count("knowledge_source");
        jdbc.execute("ALTER TABLE " + SCHEMA + ".knowledge_audit_event DISABLE TRIGGER kg_audit_immutable");
        try {
            var error = expect("POST", "/api/knowledge/sources", body(), aToken, 503);
            assertThat(error.path("code").asText()).isEqualTo("schema_not_ready");
            expect("GET", "/api/expert/profile", null, aToken, 200);
            assertThat(count("knowledge_source")).isEqualTo(before);
        } finally {
            jdbc.execute("ALTER TABLE " + SCHEMA + ".knowledge_audit_event ENABLE TRIGGER kg_audit_immutable");
        }
    }

    @Test
    void disabledAndMissingProfilesFailClosedWithoutSavingDrafts() throws Exception {
        var created = expect("POST", "/api/knowledge/sources", body(), aToken, 201);
        long before = count("knowledge_source");
        Long id = aProfile.path("userId").asLong();
        jdbc.update("UPDATE " + SCHEMA + ".app_user SET enabled=false WHERE id=?", id);
        expect("GET", sourcePath(created), null, aToken, 401);
        expect("PUT", revPath(created), saving(created), aToken, 401);
        jdbc.update("UPDATE " + SCHEMA + ".app_user SET enabled=true WHERE id=?", id);
        // No EXPERT status audit fixture: profile deletion is local and does not modify the integrated migration.
        jdbc.update("DELETE FROM " + SCHEMA + ".expert_profile WHERE user_id=?",
                pendingProfile.path("userId").asLong());
        expect("GET", "/api/knowledge/sources", null, pendingToken, 403);
        expect("POST", "/api/knowledge/sources", body(), pendingToken, 403);
        var orphan = account(Role.EXPERT, null);
        String orphanToken = jwt.generateAccessToken(orphan);
        expect("GET", "/api/knowledge/sources", null, orphanToken, 403);
        expect("POST", "/api/knowledge/sources", body(), orphanToken, 403);
        users.delete(orphan);
        users.flush();
        expect("GET", "/api/knowledge/sources", null, orphanToken, 401);
        jdbc.update("UPDATE " + SCHEMA + ".app_user SET enabled=false WHERE id=?", admin.getId());
        expect("POST", "/api/knowledge/sources", body(), adminToken, 401);
        assertThat(count("knowledge_source")).isEqualTo(before);
    }

    @Test
    void concurrentSuspensionAndDraftSaveSerializeWithoutStaleVerifiedAuthority() throws Exception {
        var c = expect("POST", "/api/knowledge/sources", body(), aToken, 201);
        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var save = executor.submit(() -> {
                start.await();
                return request("PUT", revPath(c), saving(c), aToken).statusCode();
            });
            var suspend = executor.submit(() -> {
                start.await();
                return request("POST", "/api/admin/experts/" + aProfile.path("id").asLong() + "/suspend",
                        Map.of("version", aProfile.path("version").asLong(), "reason", "TEST-concurrent suspension"),
                        adminToken).statusCode();
            });
            start.countDown();
            int saved = save.get(30, TimeUnit.SECONDS);
            assertThat(suspend.get(30, TimeUnit.SECONDS)).isEqualTo(200);
            assertThat(saved).isIn(200, 403);
            var history = expect("GET", sourcePath(c) + "/history", null, aToken, 200);
            assertThat(history.path("totalElements").asLong()).isEqualTo(saved == 200 ? 2 : 1);
            expect("POST", "/api/knowledge/sources", body(), aToken, 403);
            var fresh = expect("GET", revPath(c), null, aToken, 200);
            var wrapper = JSON.createObjectNode();
            wrapper.set("revision", fresh);
            expect("PUT", revPath(c), saving(wrapper), aToken, 403);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void blockedProfileTransitionUsesExistingExpertGuardWithoutAccountLockDeadlock() throws Exception {
        var created = expect("POST", "/api/knowledge/sources", body(), aToken, 201);
        var executor = Executors.newSingleThreadExecutor();
        try (var db = TestDatabaseGuard.connection()) {
            db.setAutoCommit(false);
            try (var statement = db.createStatement()) {
                statement.setQueryTimeout(5);
                int blocker;
                try (var result = statement.executeQuery("SELECT pg_backend_pid()")) {
                    result.next();
                    blocker = result.getInt(1);
                }
                // Same profile-first row lock held by an EXPERT status UPDATE before its account guard.
                statement.executeQuery("SELECT id FROM " + SCHEMA + ".expert_profile WHERE id="
                        + aProfile.path("id").asLong() + " FOR UPDATE").close();
                var save = executor
                        .submit(() -> request("PUT", revPath(created), saving(created), aToken).statusCode());
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                boolean waiting = false;
                while (System.nanoTime() < deadline) {
                    waiting = Boolean.TRUE.equals(jdbc.queryForObject(
                            "SELECT EXISTS(SELECT FROM pg_stat_activity a WHERE ?=ANY(pg_blocking_pids(a.pid)) AND a.query LIKE ?)",
                            Boolean.class, blocker, "%expert_profile%"));
                    if (waiting) {
                        break;
                    }
                    Thread.sleep(20);
                }
                assertThat(waiting).as("Governance save holds its account lock and waits on the profile").isTrue();
                // Fires the unchanged Phase 1A account FOR SHARE guard while Governance holds its account lock.
                statement.executeUpdate("UPDATE " + SCHEMA
                        + ".expert_profile SET verification_status='SUSPENDED',suspended_at=now(),suspended_by="
                        + admin.getId() + ",suspension_reason='TEST-controlled concurrency',version=version+1 WHERE id="
                        + aProfile.path("id").asLong());
                db.commit();
                assertThat(save.get(15, TimeUnit.SECONDS)).isEqualTo(403);
                var fresh = expect("GET", revPath(created), null, aToken, 200);
                assertThat(fresh).isEqualTo(created.path("revision"));
                assertThat(expect("GET", sourcePath(created) + "/history", null, aToken, 200).path("totalElements")
                        .asLong()).isEqualTo(1);
            } finally {
                db.rollback();
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"unique_index", "expert_when", "role_check"})
    void r2IncompatibleCatalogBlocksDraftApisWithoutChangingExpertReadBehavior(String fault) throws Exception {
        var created = expect("POST", "/api/knowledge/sources", body(), aToken, 201);
        long sourceCount = count("knowledge_source"), auditCount = count("knowledge_audit_event");
        try {
            switch (fault) {
                case "unique_index" -> jdbc.execute("CREATE UNIQUE INDEX r2_http_owner_rule ON " + SCHEMA
                        + ".knowledge_source(owner_user_id) WHERE owner_user_id=" + aProfile.path("userId").asLong());
                case "expert_when" -> {
                    jdbc.execute("DROP TRIGGER expert_profile_account_guard ON " + SCHEMA + ".expert_profile");
                    jdbc.execute("CREATE TRIGGER expert_profile_account_guard BEFORE INSERT OR UPDATE ON " + SCHEMA
                            + ".expert_profile FOR EACH ROW WHEN (false) EXECUTE FUNCTION " + SCHEMA
                            + ".expert_profile_account_guard()");
                }
                case "role_check" -> {
                    jdbc.execute("ALTER TABLE " + SCHEMA + ".app_user DROP CONSTRAINT ck_app_user_role_farm");
                    jdbc.execute(
                            "ALTER TABLE " + SCHEMA + ".app_user ADD CONSTRAINT ck_app_user_role_farm CHECK(true)");
                }
                default -> throw new IllegalStateException();
            }
            for (String path : List.of("/api/knowledge/sources", sourcePath(created), revPath(created),
                    sourcePath(created) + "/history")) {
                assertThat(expect("GET", path, null, aToken, 503).path("code").asText()).as(fault)
                        .isEqualTo("schema_not_ready");
            }
            expect("POST", "/api/knowledge/sources", body(), aToken, 503);
            expect("PUT", revPath(created), saving(created), aToken, 503);
            expect("GET", "/api/expert/profile", null, aToken, 200);
            assertThat(count("knowledge_source")).isEqualTo(sourceCount);
            assertThat(count("knowledge_audit_event")).isEqualTo(auditCount);
        } finally {
            switch (fault) {
                case "unique_index" -> jdbc.execute("DROP INDEX IF EXISTS " + SCHEMA + ".r2_http_owner_rule");
                case "expert_when" -> {
                    jdbc.execute("DROP TRIGGER expert_profile_account_guard ON " + SCHEMA + ".expert_profile");
                    jdbc.execute("CREATE TRIGGER expert_profile_account_guard BEFORE INSERT OR UPDATE ON " + SCHEMA
                            + ".expert_profile FOR EACH ROW EXECUTE FUNCTION " + SCHEMA
                            + ".expert_profile_account_guard()");
                }
                case "role_check" -> {
                    jdbc.execute("ALTER TABLE " + SCHEMA + ".app_user DROP CONSTRAINT ck_app_user_role_farm");
                    jdbc.execute("ALTER TABLE " + SCHEMA
                            + ".app_user ADD CONSTRAINT ck_app_user_role_farm CHECK ((role IN ('ADMIN','EXPERT') AND farm_id IS NULL) OR (role='OWNER' AND farm_id IS NOT NULL))");
                }
            }
        }
        assertThat(expect("GET", revPath(created), null, aToken, 200)).isEqualTo(created.path("revision"));
    }

    @AfterAll
    static void cleanup() throws Exception {
        Files.createDirectories(OUT);
        Files.writeString(OUT.resolve("http-evidence.json"),
                JSON.writerWithDefaultPrettyPrinter().writeValueAsString(EVIDENCE));
        try (var db = TestDatabaseGuard.connection(); var s = db.createStatement()) {
            if (!SCHEMA.matches("test_knowledge_[a-f0-9]{32}")) {
                throw new IllegalStateException("Unsafe schema");
            }
            s.execute("DROP SCHEMA " + SCHEMA + " CASCADE");
        }
        Files.writeString(OUT.resolve("cleanup.txt"), "Dropped only " + SCHEMA
                + " from the separate local test database; development/shared DB unchanged.\n");
    }
}
