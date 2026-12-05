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
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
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
import ctu.project.duricare.knowledge.publication.config.PublicationConfig;
import ctu.project.duricare.knowledge.publication.exception.PublicationException;
import ctu.project.duricare.knowledge.publication.repository.PublicationRepository;
import ctu.project.duricare.notification.service.NotificationSender;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;
import ctu.project.duricare.weather.service.WeatherService;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.matches;
import static org.mockito.Mockito.nullable;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "knowledge.publication.api-enabled=true", "knowledge.publication.embedding-model-id=TEST-model",
        "knowledge.publication.embedding-model-revision=TEST-fixed", "knowledge.publication.dimension=3",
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
class PublicationIntegrationTest {
    // Explicit historical schema fixture only; guarded disposable datasource.
    static final String SCHEMA = "test_gov002_b_" + UUID.randomUUID().toString().replace("-", "");
    static final JsonMapper JSON = JsonMapper.builder().build();
    static final List<Map<String, Object>> EVIDENCE = Collections.synchronizedList(new ArrayList<>());
    static final Path OUT = Path.of("target/publication/http");

    static String sql(String file) throws Exception {
        return new String(Objects.requireNonNull(PublicationIntegrationTest.class.getResourceAsStream("/db/" + file))
                .readAllBytes(), StandardCharsets.UTF_8).replace("__SCHEMA__", SCHEMA);
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) throws Exception {
        GovernanceHttpFixture.createModel(SCHEMA);
        try (var db = TestDatabaseGuard.connection(); var statement = db.createStatement()) {
            // Existing fixture explicitly creates ORM schema. Remove only the NEW
            // empty mappings here so this test exercises our explicit expansion.
            statement.execute("DROP TABLE " + SCHEMA + ".knowledge_publication_event," + SCHEMA
                    + ".knowledge_publication_run," + SCHEMA + ".knowledge_publication_job," + SCHEMA
                    + ".knowledge_publication," + SCHEMA + ".knowledge_publication_head CASCADE");
            statement.execute(sql("knowledge-publication-foundation.sql"));
        }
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

    @MockitoSpyBean
    PublicationRepository publicationWrites;
    @MockitoSpyBean
    PublicationConfig apiConfig;

    JsonNode approved() throws Exception {
        return approved(create());
    }

    JsonNode approved(JsonNode created) throws Exception {
        var a = assign(submit(created), bProfile);
        var r = a.path("revision");
        var decision = Map.of("version", r.path("version").asLong(), "assignmentVersion", a.path("version").asLong(),
                "outcome", "APPROVED", "reason", "TEST professional fixture only", "assessedTier", "C", "tierRationale",
                "TEST synthetic rationale", "conflictOfInterestDeclared", false, "checkedSource", true,
                "checkedFaithfulness", true, "checkedApplicability", true);
        expect("POST", review(a) + "/decision", decision, bToken, 200);
        return expect("GET", "/api/knowledge/revisions/" + r.path("id").asText(), null, adminToken, 200);
    }

    String pubSource(JsonNode r) {
        return "/api/admin/knowledge/sources/" + r.path("sourceId").asText() + "/publications";
    }

    ObjectNode publishBody(JsonNode r, long version) {
        var b = JSON.createObjectNode();
        b.put("requestId", UUID.randomUUID().toString());
        b.put("version", version);
        b.put("revisionId", r.path("id").asText());
        b.put("revisionVersion", r.path("version").asLong());
        b.put("reason", "TEST publish");
        b.put("disclosureConfirmed", true);
        return b;
    }

    String pub(JsonNode result) {
        return "/api/admin/knowledge/publications/" + result.path("publication").path("id").asText();
    }

    ObjectNode mutation(long version) {
        var b = JSON.createObjectNode();
        b.put("requestId", UUID.randomUUID().toString());
        b.put("version", version);
        b.put("reason", "TEST administrator reason");
        return b;
    }

    long scopedCount(String table, String column, String id) {
        return jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA + "." + table + " WHERE " + column + "=?::uuid",
                Long.class, id);
    }

    @Test
    void approvedPublishReceiptProjectionAndRevokePreserveProfessionalHistory() throws Exception {
        var r = approved();
        String rid = r.path("id").asText();
        long oldDecisions = count("knowledge_review_decision"), oldAudit = count("knowledge_audit_event");
        var body = publishBody(r, 0);
        var result = expect("POST", pubSource(r), body, adminToken, 202);
        assertThat(result.path("publication").path("status").asText()).isEqualTo("PENDING");
        assertThat(result.path("job").path("status").asText()).isEqualTo("QUEUED");
        var detail = expect("GET", pub(result), null, adminToken, 200);
        assertThat(detail.path("acceptedIndexRunId").isNull()).isTrue();
        assertThat(detail.path("manifest").toString()).doesNotContain("originalExcerpt", "evidenceReference", "authors",
                "reviewerUserId", "rationale");
        var replay = expect("POST", pubSource(r), body, adminToken, 202);
        assertThat(replay.path("replayed").asBoolean()).isTrue();
        assertThat(replay.path("publication")).isEqualTo(result.path("publication"));
        expect("POST", pubSource(r), body.deepCopy().put("reason", "TEST changed"), adminToken, 409);
        var revoke = mutation(1);
        var revoked = expect("POST", pub(result) + "/revoke", revoke, adminToken, 200);
        assertThat(revoked.path("publication").path("status").asText()).isEqualTo("REVOKED");
        assertThat(revoked.path("head").path("pendingPublicationId").isNull()).isTrue();
        assertThat(revoked.path("job").isNull()).isTrue();
        var lateReplay = expect("POST", pubSource(r), body, adminToken, 202);
        assertThat(lateReplay.path("publication").path("status").asText()).isEqualTo("PENDING");
        expect("POST", pub(result) + "/revoke", mutation(2), adminToken, 409);
        var events = expect("GET", pub(result) + "/events", null, adminToken, 200);
        assertThat(events.path("totalElements").asLong()).isEqualTo(2);
        var operation = expect("GET", "/api/admin/knowledge/publication-operations/" + body.path("requestId").asText(),
                null, adminToken, 200);
        assertThat(operation.path("response").path("replayed").asBoolean()).isFalse();
        assertThat(count("knowledge_review_decision")).isEqualTo(oldDecisions);
        assertThat(count("knowledge_audit_event")).isEqualTo(oldAudit);
        assertThat(scopedCount("knowledge_publication", "revision_id", rid)).isEqualTo(1);
        var again = expect("POST", pubSource(r), publishBody(r, 2), adminToken, 202);
        assertThat(again.path("publication").path("generation").asLong()).isEqualTo(2);
        verifyNoInteractions(chat, vectorStore, qdrant, notifications);
    }

    @Test
    void allNewRoutesDenyAnonymousExpertOwnerBeforeInvalidBodyOrResource() throws Exception {
        String id = UUID.randomUUID().toString();
        var routes = List.of(new String[]{"GET", "sources/" + id + "/publication-head"},
                new String[]{"POST", "sources/" + id + "/publications"}, new String[]{"GET", "publications"},
                new String[]{"GET", "publications/" + id}, new String[]{"POST", "publications/" + id + "/retry"},
                new String[]{"POST", "publications/" + id + "/revoke"},
                new String[]{"GET", "publications/" + id + "/jobs"}, new String[]{"GET", "publication-jobs/" + id},
                new String[]{"POST", "publication-jobs/" + id + "/retry-cleanup"},
                new String[]{"GET", "publications/" + id + "/events"},
                new String[]{"GET", "publication-operations/" + id});
        for (var route : routes) {
            String path = "/api/admin/knowledge/" + route[1];
            Object body = route[0].equals("POST") ? Map.of() : null;
            expect(route[0], path, body, null, 401);
            expect(route[0], path, body, ownerToken, 403);
            expect(route[0], path, body, aToken, 403);
        }
        expect("GET", "/api/admin/knowledge/publications/" + id, null, adminToken, 404);
        expect("GET", "/api/admin/knowledge/publication-operations/" + id, null, adminToken, 404);
    }

    @Test
    void strictBodiesQueriesVersionsAndPaginationNeverCreateJobs() throws Exception {
        var r = approved();
        long jobs = count("knowledge_publication_job");
        var valid = publishBody(r, 0);
        var invalid = new ArrayList<ObjectNode>();
        invalid.add(valid.deepCopy().put("actorUserId", admin.getId()));
        invalid.add(valid.deepCopy().put("version", "0"));
        invalid.add(valid.deepCopy().put("version", -1));
        invalid.add(valid.deepCopy().put("version", 0.0));
        invalid.add(valid.deepCopy().put("disclosureConfirmed", false));
        invalid.add(valid.deepCopy().putNull("reason"));
        invalid.add(valid.deepCopy().put("reason", " "));
        invalid.add(valid.deepCopy().put("reason", "x".repeat(4001)));
        var missing = valid.deepCopy();
        missing.remove("requestId");
        invalid.add(missing);
        for (var body : invalid) {
            expect("POST", pubSource(r), body, adminToken, 400);
        }
        expect("POST", pubSource(r), valid.deepCopy().put("reason", "x".repeat(17000)), adminToken, 413);
        expect("GET", "/api/admin/knowledge/publications?page=-1", null, adminToken, 400);
        expect("GET", "/api/admin/knowledge/publications?size=101", null, adminToken, 400);
        expect("GET", "/api/admin/knowledge/publications?size=1&size=2", null, adminToken, 400);
        expect("GET", "/api/admin/knowledge/publications?status=APPROVED", null, adminToken, 400);
        expect("GET", "/api/admin/knowledge/publications?actorUserId=1", null, adminToken, 400);
        assertThat(count("knowledge_publication_job")).isEqualTo(jobs);
    }

    @Test
    void concurrentIdenticalRequestReplaysOneCommitAndDifferentKeysConflict() throws Exception {
        var r = approved();
        var body = publishBody(r, 0);
        var pool = Executors.newFixedThreadPool(2);
        var gate = new CountDownLatch(1);
        try {
            var a = pool.submit(() -> {
                gate.await();
                return request("POST", pubSource(r), body, adminToken);
            });
            var b = pool.submit(() -> {
                gate.await();
                return request("POST", pubSource(r), body, adminToken);
            });
            gate.countDown();
            var first = a.get(30, TimeUnit.SECONDS);
            var second = b.get(30, TimeUnit.SECONDS);
            assertThat(first.statusCode()).isEqualTo(202);
            assertThat(second.statusCode()).isEqualTo(202);
            assertThat(JSON.readTree(first.body()).path("publication").path("id"))
                    .isEqualTo(JSON.readTree(second.body()).path("publication").path("id"));
            assertThat(scopedCount("knowledge_publication", "revision_id", r.path("id").asText())).isEqualTo(1);
            expect("POST", pubSource(r), publishBody(r, 0), adminToken, 409);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void competingNewKeysOneWinsWithExactlyOneHeadIncrement() throws Exception {
        var r = approved();
        var first = publishBody(r, 0);
        var second = publishBody(r, 0);
        var pool = Executors.newFixedThreadPool(2);
        var gate = new CountDownLatch(1);
        try {
            var a = pool.submit(() -> {
                gate.await();
                return request("POST", pubSource(r), first, adminToken).statusCode();
            });
            var b = pool.submit(() -> {
                gate.await();
                return request("POST", pubSource(r), second, adminToken).statusCode();
            });
            gate.countDown();
            assertThat(List.of(a.get(30, TimeUnit.SECONDS), b.get(30, TimeUnit.SECONDS))).containsExactlyInAnyOrder(202,
                    409);
        } finally {
            pool.shutdownNow();
        }
        var head = expect("GET", "/api/admin/knowledge/sources/" + r.path("sourceId").asText() + "/publication-head",
                null, adminToken, 200);
        assertThat(head.path("version").asLong()).isEqualTo(1);
    }

    @Test
    void unknownAuditTriggerBlocksBeforeAnyWrites() throws Exception {
        var r = approved();
        String id = r.path("sourceId").asText();
        jdbc.execute("CREATE FUNCTION " + SCHEMA
                + ".test_fail_audit() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'TEST injected audit failure'; END $$");
        jdbc.execute("CREATE TRIGGER test_fail_audit BEFORE INSERT ON " + SCHEMA
                + ".knowledge_publication_event FOR EACH ROW EXECUTE FUNCTION " + SCHEMA + ".test_fail_audit()");
        // Catalog guard correctly blocks this unknown trigger before writes.
        expect("POST", pubSource(r), publishBody(r, 0), adminToken, 503);
        jdbc.execute("DROP TRIGGER test_fail_audit ON " + SCHEMA + ".knowledge_publication_event");
        jdbc.execute("DROP FUNCTION " + SCHEMA + ".test_fail_audit()");
        assertThat(scopedCount("knowledge_publication", "source_id", id)).isZero();
        assertThat(scopedCount("knowledge_publication_head", "source_id", id)).isZero();
    }

    @Test
    void auditWriteFailureRollsBackHeadJobPublicationAndReceiptInSameTransaction() throws Exception {
        var r = approved();
        var body = publishBody(r, 0);
        String source = r.path("sourceId").asText();
        doThrow(new DataIntegrityViolationException("TEST injected audit write failure")).when(publicationWrites)
                .event(any(), anyLong(), anyString(), nullable(String.class), anyString(), anyInt(), anyString());
        expect("POST", pubSource(r), body, adminToken, 500);
        assertThat(scopedCount("knowledge_publication", "source_id", source)).isZero();
        assertThat(scopedCount("knowledge_publication_head", "source_id", source)).isZero();
        assertThat(scopedCount("knowledge_publication_event", "source_id", source)).isZero();
        expect("GET", "/api/admin/knowledge/publication-operations/" + body.path("requestId").asText(), null,
                adminToken, 404);
    }

    @Test
    void noActivationRunsOrHistoryDeletionAndDirectCoherenceGuard() throws Exception {
        var r = approved();
        var result = expect("POST", pubSource(r), publishBody(r, 0), adminToken, 202);
        String id = result.path("publication").path("id").asText();
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE " + SCHEMA + ".knowledge_publication SET status='ACTIVE',activated_at=now() WHERE id=?::uuid",
                id)).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM " + SCHEMA + ".knowledge_publication WHERE id=?::uuid", id))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.execute("TRUNCATE " + SCHEMA + ".knowledge_publication_event"))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE " + SCHEMA
                        + ".knowledge_publication_head SET version=version+1,updated_at=now() WHERE source_id=?::uuid",
                r.path("sourceId").asText())).isInstanceOf(DataAccessException.class);
        assertThat(count("knowledge_publication_run")).isZero();
        expect("POST", pub(result) + "/retry", mutation(1), adminToken, 409);
        expect("POST",
                "/api/admin/knowledge/publication-jobs/" + result.path("job").path("id").asText() + "/retry-cleanup",
                mutation(1), adminToken, 409);
        verifyNoInteractions(chat, vectorStore, qdrant, notifications);
    }

    @Test
    void unsupportedRevisionAndVirtualHeadReadDoNotWrite() throws Exception {
        var c = create();
        var r = c.path("revision");
        String source = c.path("source").path("id").asText();
        var head = expect("GET", "/api/admin/knowledge/sources/" + source + "/publication-head", null, adminToken, 200);
        assertThat(head.path("version").asLong()).isZero();
        assertThat(scopedCount("knowledge_publication_head", "source_id", source)).isZero();
        expect("POST", pubSource(r), publishBody(r, 0), adminToken, 400);
        assertThat(scopedCount("knowledge_publication", "source_id", source)).isZero();
    }

    @Test
    void reviewerSuspensionDoesNotRewriteApprovedSnapshotOrBlockPublication() throws Exception {
        var r = approved();
        transition(bProfile, "suspend");
        var result = expect("POST", pubSource(r), publishBody(r, 0), adminToken, 202);
        assertThat(result.path("publication").path("assessedTier").asText()).isEqualTo("C");
    }

    @Test
    void listDetailJobEventsScopeAndForeignReceiptVisibility() throws Exception {
        var r = approved();
        var body = publishBody(r, 0);
        var result = expect("POST", pubSource(r), body, adminToken, 202);
        String id = result.path("publication").path("id").asText();
        var list = expect("GET",
                "/api/admin/knowledge/publications?sourceId=" + r.path("sourceId").asText() + "&size=1", null,
                adminToken, 200);
        assertThat(list.path("totalElements").asLong()).isEqualTo(1);
        assertThat(list.path("content").get(0).path("id").asText()).isEqualTo(id);
        var jobs = expect("GET", pub(result) + "/jobs?kind=INDEX&status=QUEUED", null, adminToken, 200);
        assertThat(jobs.path("totalElements").asLong()).isEqualTo(1);
        var job = expect("GET", "/api/admin/knowledge/publication-jobs/" + result.path("job").path("id").asText()
                + "?runPage=0&runSize=1", null, adminToken, 200);
        assertThat(job.path("runs").path("totalElements").asLong()).isZero();
        assertThat(job.toString()).doesNotContain("leaseOwner", "password", "token");
        String other = jwt.generateAccessToken(account(Role.ADMIN, null));
        expect("GET", "/api/admin/knowledge/publication-operations/" + body.path("requestId").asText(), null, other,
                404);
        var response = request("GET", pub(result), null, adminToken);
        assertThat(response.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
    }

    @Test
    void failedIndexFixtureRetriesNewJobWithoutChangingManifestAndReplays() throws Exception {
        var r = approved();
        var result = expect("POST", pubSource(r), publishBody(r, 0), adminToken, 202);
        String job = result.path("job").path("id").asText();
        String id = result.path("publication").path("id").asText();
        // Explicit synthetic FUTURE-worker history fixture. Package A itself cannot
        // execute worker transitions. Restore the exact guard before any API call.
        jdbc.execute("ALTER TABLE " + SCHEMA + ".knowledge_publication_job DISABLE TRIGGER kp_guard");
        try {
            jdbc.update("UPDATE " + SCHEMA
                    + ".knowledge_publication_job SET status='FAILED',error_code='MANIFEST_MISMATCH',created_at=created_at-interval '1 second' WHERE id=?::uuid",
                    job);
        } finally {
            jdbc.execute("ALTER TABLE " + SCHEMA + ".knowledge_publication_job ENABLE TRIGGER kp_guard");
        }
        var body = mutation(1);
        var retried = expect("POST", pub(result) + "/retry", body, adminToken, 202);
        assertThat(retried.path("job").path("id").asText()).isNotEqualTo(job);
        assertThat(retried.path("publication").path("id").asText()).isEqualTo(id);
        assertThat(retried.path("publication").path("manifestHash"))
                .isEqualTo(result.path("publication").path("manifestHash"));
        assertThat(scopedCount("knowledge_publication_job", "publication_id", id)).isEqualTo(2);
        assertThat(expect("POST", pub(result) + "/retry", body, adminToken, 202).path("replayed").asBoolean()).isTrue();
        assertThat(expect("POST", pub(result) + "/retry", mutation(2), adminToken, 409).path("code").asText())
                .isEqualTo("invalid_state");
        verifyNoInteractions(chat, vectorStore, qdrant, notifications);
    }

    @Test
    void failedCleanupFixtureRetriesOnlyCleanupAndPreservesRevoke() throws Exception {
        var r = approved();
        var result = expect("POST", pubSource(r), publishBody(r, 0), adminToken, 202);
        expect("POST", pub(result) + "/revoke", mutation(1), adminToken, 200);
        String id = result.path("publication").path("id").asText(), job = UUID.randomUUID().toString();
        jdbc.execute("ALTER TABLE " + SCHEMA + ".knowledge_publication_job DISABLE TRIGGER kp_guard");
        try {
            jdbc.update("INSERT INTO " + SCHEMA
                    + ".knowledge_publication_job(id,publication_id,kind,status,created_at,updated_at,cleanup_target,error_code) VALUES (?::uuid,?::uuid,'CLEANUP','FAILED',now()-interval '1 second',now(),?::jsonb,'CLEANUP_FAILED')",
                    job, id, "{\"publicationId\":\"" + id + "\",\"indexRunIds\":null}");
        } finally {
            jdbc.execute("ALTER TABLE " + SCHEMA + ".knowledge_publication_job ENABLE TRIGGER kp_guard");
        }
        var retried = expect("POST", "/api/admin/knowledge/publication-jobs/" + job + "/retry-cleanup", mutation(2),
                adminToken, 202);
        assertThat(retried.path("job").path("kind").asText()).isEqualTo("CLEANUP");
        assertThat(retried.path("publication").path("status").asText()).isEqualTo("REVOKED");
        assertThat(retried.path("head").path("pendingPublicationId").isNull()).isTrue();
        assertThat(count("knowledge_publication_run")).isZero();
    }

    @Test
    void duplicateJsonKeysTrailingDocumentsAndUtf16OverflowAreRejected() throws Exception {
        var r = approved();
        String valid = JSON.writeValueAsString(publishBody(r, 0));
        for (String body : List.of(valid.substring(0, valid.length() - 1) + ",\"version\":0}", valid + " {}",
                JSON.writeValueAsString(publishBody(r, 0).put("reason", "😀".repeat(2001))))) {
            var req = HttpRequest.newBuilder(URI.create("http://localhost:" + port + pubSource(r)))
                    .timeout(Duration.ofSeconds(30)).header("Authorization", "Bearer " + adminToken)
                    .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build();
            var response = http.send(req, HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(400);
        }
        assertThat(scopedCount("knowledge_publication", "revision_id", r.path("id").asText())).isZero();
    }

    @Test
    void disabledApiRejectsBeforeEmptyBodyOrInvalidPathAndQueryBindingAfterRoleCheck() throws Exception {
        doThrow(new PublicationException(503, "publication_disabled")).when(apiConfig).requireApi();
        String path = "/api/admin/knowledge/sources/not-a-uuid/publications?unexpected=1";
        expect("POST", path, null, null, 401);
        expect("POST", path, null, aToken, 403);
        var response = expect("POST", path, null, adminToken, 503);
        assertThat(response.path("code").asText()).isEqualTo("publication_disabled");
        expect("GET", "/api/admin/knowledge/publications?page=bad", null, adminToken, 503);
    }

    @Test
    void projectionWireUrlMustMatchFrozenSchemaWithoutRewritingApprovedMetadata() throws Exception {
        var input = body();
        ((ObjectNode) input.path("metadata")).put("sourceUrl", "HTTPS://example.invalid/TEST");
        var r = approved(expect("POST", "/api/knowledge/sources", input, aToken, 201));
        var error = expect("POST", pubSource(r), publishBody(r, 0), adminToken, 400);
        assertThat(error.path("code").asText()).isEqualTo("publication_ineligible");
        var preserved = expect("GET", "/api/knowledge/revisions/" + r.path("id").asText(), null, adminToken, 200);
        assertThat(preserved.path("status").asText()).isEqualTo("APPROVED");
        assertThat(preserved.path("metadata").path("sourceUrl").asText()).isEqualTo("HTTPS://example.invalid/TEST");
        assertThat(scopedCount("knowledge_publication", "revision_id", r.path("id").asText())).isZero();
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
