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
import java.util.LinkedHashMap;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.embedding.EmbeddingModel;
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
import ctu.project.duricare.knowledge.governance.entity.KnowledgeReviewDecision;
import ctu.project.duricare.knowledge.governance.repository.KnowledgeAuditRepository;
import ctu.project.duricare.knowledge.governance.repository.KnowledgeChunkRepository;
import ctu.project.duricare.knowledge.governance.repository.KnowledgeDecisionRepository;
import ctu.project.duricare.notification.service.NotificationSender;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;
import ctu.project.duricare.weather.service.WeatherService;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.filter;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.argThat;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.matches;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.startsWith;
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
class KnowledgeDecisionIntegrationTest {
    // Explicit historical schema fixture only; guarded disposable datasource.
    static final String SCHEMA = "test_gov002_c_" + UUID.randomUUID().toString().replace("-", "");
    static final JsonMapper JSON = JsonMapper.builder().build();
    static final List<Map<String, Object>> EVIDENCE = Collections.synchronizedList(new ArrayList<>());
    static final Path OUT = Path.of("target/gov-002/package-c-http");

    static String sql(String file) throws Exception {
        return new String(
                Objects.requireNonNull(KnowledgeDecisionIntegrationTest.class.getResourceAsStream("/db/" + file))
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
    @MockitoSpyBean
    KnowledgeAuditRepository auditWrites;
    @MockitoSpyBean
    KnowledgeDecisionRepository decisionWrites;
    @MockitoBean
    EmbeddingModel embeddings;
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

    JsonNode assigned() throws Exception {
        return assign(submit(create()), bProfile);
    }

    ObjectNode decision(JsonNode a, String outcome) {
        var d = JSON.createObjectNode();
        d.put("version", a.path("revision").path("version").asLong());
        d.put("assignmentVersion", a.path("version").asLong());
        d.put("outcome", outcome);
        d.put("reason", "TEST professional decision, synthetic evidence only");
        d.put("assessedTier", outcome.equals("APPROVED") ? "B" : "UNKNOWN");
        if (outcome.equals("APPROVED")) {
            d.put("tierRationale", "TEST simulated tier assessment");
        } else {
            d.putNull("tierRationale");
        }
        d.put("conflictOfInterestDeclared", false);
        d.put("checkedSource", true);
        d.put("checkedFaithfulness", true);
        d.put("checkedApplicability", true);
        d.putArray("chunkComments");
        return d;
    }

    JsonNode decide(JsonNode a, String outcome) throws Exception {
        return expect("POST", review(a) + "/decision", decision(a, outcome), bToken, 200);
    }

    @Test
    void K25_approvalIsAtomicAndBoundToExactSnapshotAndPolicy() throws Exception {
        var a = assigned();
        var d = decide(a, "APPROVED");
        assertThat(d.path("revision").path("status").asText()).isEqualTo("APPROVED");
        assertThat(d.path("assignment").path("status").asText()).isEqualTo("COMPLETED");
        assertThat(d.path("decision").path("revisionId")).isEqualTo(a.path("revisionId"));
        assertThat(d.path("revision").path("assessedTier").asText()).isEqualTo("B");
        assertThat(d.path("decision").path("decidedAt").asText()).isEqualTo("2026-10-18T00:00:00Z");
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM " + SCHEMA + ".knowledge_audit_event WHERE assignment_id=? AND action='DECIDED'",
                Long.class, UUID.fromString(a.path("id").asText()))).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"tier", "rationale", "reason", "checks", "missing_checks", "outcome"})
    void K26_invalidApprovalDoesNotPartiallyDecide(String fault) throws Exception {
        var a = assigned();
        var d = decision(a, "APPROVED");
        switch (fault) {
            case "tier" -> d.put("assessedTier", "UNKNOWN");
            case "rationale" -> d.put("tierRationale", "");
            case "reason" -> d.put("reason", "");
            case "checks" -> d.put("checkedSource", false);
            case "missing_checks" -> d.remove("checkedFaithfulness");
            case "outcome" -> d.put("outcome", "DRAFT");
        }
        expect("POST", review(a) + "/decision", d, bToken, 400);
        assertThat(expect("GET", review(a), null, bToken, 200).path("status").asText()).isEqualTo("ACTIVE");
    }

    @Test
    void K27_changesRequestedCloneResubmitAndApprovePreservesV1() throws Exception {
        var a = assigned();
        var old = decide(a, "CHANGES_REQUESTED").path("revision");
        var source = "/api/knowledge/sources/" + old.path("sourceId").asText();
        var n = expect("POST", source + "/revisions",
                Map.of("baseRevisionId", old.path("id").asText(), "baseVersion", old.path("version").asLong()), aToken,
                201);
        assertThat(n.path("chunks")).isEqualTo(old.path("chunks"));
        var submitted = expect("POST", "/api/knowledge/revisions/" + n.path("id").asText() + "/submit",
                Map.of("version", n.path("version").asLong()), aToken, 200);
        decide(assign(submitted, bProfile), "APPROVED");
        assertThat(expect("GET", "/api/knowledge/revisions/" + old.path("id").asText(), null, aToken, 200))
                .isEqualTo(old);
        assertThat(expect("GET", review(a), null, bToken, 200).path("revision")).isEqualTo(old);
    }

    @Test
    void K28_rejectionRetainsReasonAndAllowsSubsequentRevision() throws Exception {
        var a = assigned();
        var d = decide(a, "REJECTED");
        assertThat(d.path("decision").path("reason").asText()).startsWith("TEST");
        var r = d.path("revision");
        expect("POST", "/api/knowledge/sources/" + r.path("sourceId").asText() + "/revisions",
                Map.of("baseRevisionId", r.path("id").asText(), "baseVersion", r.path("version").asLong()), aToken,
                201);
    }

    @Test
    void K29_onlyCurrentVerifiedReviewerCanDecide() throws Exception {
        var a = assigned();
        var d = decision(a, "APPROVED");
        expect("POST", review(a) + "/decision", d, adminToken, 403);
        expect("POST", review(a) + "/decision", d, aToken, 404);
        expect("POST", review(a) + "/decision", d, token(expert(true)), 404);
        expect("POST", review(a) + "/decision", d, null, 401);
    }

    @ParameterizedTest
    @ValueSource(strings = {"suspend", "disable"})
    void K30_committedLossOfEligibilityBlocksDecision(String mode) throws Exception {
        var a = assigned();
        if (mode.equals("suspend")) {
            transition(bProfile, "suspend");
        } else {
            jdbc.update("UPDATE " + SCHEMA + ".app_user SET enabled=false WHERE id=?",
                    bProfile.path("userId").asLong());
        }
        expect("POST", review(a) + "/decision", decision(a, "APPROVED"), bToken, mode.equals("suspend") ? 403 : 401);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM " + SCHEMA + ".knowledge_review_decision WHERE assignment_id=?", Long.class,
                UUID.fromString(a.path("id").asText()))).isZero();
    }

    @Test
    void K31_profileFirstSuspensionSerializesWithoutCachedAuthorizationOrDeadlock() throws Exception {
        var a = assigned();
        var e = Executors.newSingleThreadExecutor();
        try (var db = TestDatabaseGuard.connection(); var s = db.createStatement()) {
            db.setAutoCommit(false);
            s.setQueryTimeout(10);
            int blocker;
            try (var rs = s.executeQuery("SELECT pg_backend_pid()")) {
                rs.next();
                blocker = rs.getInt(1);
            }
            s.executeQuery("SELECT id FROM " + SCHEMA + ".expert_profile WHERE id=" + bProfile.path("id").asLong()
                    + " FOR UPDATE").close();
            var result = e.submit(
                    () -> request("POST", review(a) + "/decision", decision(a, "APPROVED"), bToken).statusCode());
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            boolean waiting = false;
            while (System.nanoTime() < deadline) {
                waiting = Boolean.TRUE.equals(jdbc.queryForObject(
                        "SELECT EXISTS(SELECT FROM pg_stat_activity WHERE ?=ANY(pg_blocking_pids(pid)))", Boolean.class,
                        blocker));
                if (waiting) {
                    break;
                }
                Thread.sleep(20);
            }
            assertThat(waiting).isTrue();
            s.executeUpdate("UPDATE " + SCHEMA
                    + ".expert_profile SET verification_status='SUSPENDED',version=version+1 WHERE id="
                    + bProfile.path("id").asLong());
            db.commit();
            assertThat(result.get(15, TimeUnit.SECONDS)).isEqualTo(403);
        } finally {
            e.shutdownNow();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"decision", "withdraw", "reassign"})
    void K32_competingMutationsHaveOneWinnerAndCoherentAudit(String other) throws Exception {
        var a = assigned();
        var r = a.path("revision");
        var next = expert(true);
        var e = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var first = e.submit(() -> {
                start.await();
                return request("POST", review(a) + "/decision", decision(a, "APPROVED"), bToken).statusCode();
            });
            var second = e.submit(() -> {
                start.await();
                return switch (other) {
                    case "decision" ->
                        request("POST", review(a) + "/decision", decision(a, "REJECTED"), bToken).statusCode();
                    case "withdraw" ->
                        request("POST", "/api/knowledge/revisions/" + r.path("id").asText() + "/withdraw",
                                Map.of("version", r.path("version").asLong(), "reason", "TEST race"), aToken)
                                .statusCode();
                    default -> request("POST", adminRevision(r) + "/reassign",
                            Map.of("version", r.path("version").asLong(), "activeAssignmentId", a.path("id").asText(),
                                    "reviewerUserId", next.path("userId").asLong(), "reason", "TEST race"),
                            adminToken).statusCode();
                };
            });
            start.countDown();
            var statuses = List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS));
            assertThat(statuses.stream().filter(x -> x == 200 || x == 201).count()).isEqualTo(1);
            assertThat(statuses).contains(409);
            assertThat(
                    jdbc.queryForObject("SELECT count(*) FROM " + SCHEMA + ".knowledge_audit_event WHERE revision_id=?",
                            Long.class, UUID.fromString(r.path("id").asText())))
                    .isEqualTo(4);
        } finally {
            e.shutdownNow();
        }
    }

    @Test
    void K33_decisionsAndAuditRejectSqlUpdateDeleteAndTruncate() throws Exception {
        decide(assigned(), "APPROVED");
        for (var table : List.of("knowledge_review_decision", "knowledge_audit_event")) {
            for (var action : List.of("UPDATE " + SCHEMA + "." + table + " SET id=id",
                    "DELETE FROM " + SCHEMA + "." + table, "TRUNCATE " + SCHEMA + "." + table)) {
                assertThatThrownBy(() -> jdbc.execute(action)).isInstanceOf(DataAccessException.class);
            }
        }
    }

    @Test
    void K34_completedReviewerReadsOnlyDecidedSnapshotAfterNewDraftExists() throws Exception {
        var a = assigned();
        var d = decide(a, "APPROVED");
        var r = d.path("revision");
        var source = "/api/knowledge/sources/" + r.path("sourceId").asText();
        var n = expect("POST", source + "/revisions",
                Map.of("baseRevisionId", r.path("id").asText(), "baseVersion", r.path("version").asLong()), aToken,
                201);
        expect("GET", review(a), null, bToken, 200);
        expect("GET", "/api/knowledge/revisions/" + n.path("id").asText(), null, bToken, 404);
        expect("GET", source + "/revisions", null, bToken, 404);
        assertThat(expect("GET", "/api/knowledge/reviews/assigned?status=COMPLETED", null, bToken, 200)
                .path("totalElements").asLong()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"foreign", "duplicate", "blank"})
    void K35_invalidChunkCommentsAreRejected(String fault) throws Exception {
        var a = assigned();
        var d = decision(a, "APPROVED");
        var comments = (ArrayNode) d.path("chunkComments");
        var c = comments.addObject();
        c.put("chunkId",
                fault.equals("foreign")
                        ? UUID.randomUUID().toString()
                        : a.path("revision").path("chunks").get(0).path("chunkId").asText());
        c.put("comment", fault.equals("blank") ? "" : "TEST comment");
        if (fault.equals("duplicate")) {
            comments.add(c.deepCopy());
        }
        expect("POST", review(a) + "/decision", d, bToken, 400);
    }

    @Test
    void K36_declaredConflictRequestsReassignmentWithoutDecision() throws Exception {
        var a = assigned();
        var d = decision(a, "REJECTED");
        d.put("conflictOfInterestDeclared", true);
        var error = expect("POST", review(a) + "/decision", d, bToken, 400);
        assertThat(error.path("fieldErrors").toString()).contains("conflict_of_interest");
    }

    @Test
    void K37_privateLookupValidationAndVersionErrorsDoNotRevealAccounts() throws Exception {
        var a = assigned();
        var bad = decision(a, "APPROVED");
        bad.put("version", 999);
        expect("POST", review(a) + "/decision", bad, token(expert(true)), 404);
        expect("GET", adminRevision(a.path("revision")) + "/reviewer-candidates", null, aToken, 403);
        assertThat(expect("GET", "/api/knowledge/reviews/assigned", null, token(expert(true)), 200)
                .path("totalElements").asLong()).isZero();
    }

    @Test
    void K38_workflowNeverCallsEmbeddingVectorOrLlmProviders() throws Exception {
        decide(assigned(), "APPROVED");
        verifyNoInteractions(embeddings, chat, vectorStore, qdrant, notifications);
    }

    @Test
    void decisionAuditFailureRollsBackDecisionStatusAndAssignment() throws Exception {
        var a = assigned();
        doThrow(new IllegalStateException("TEST audit failure")).when(auditWrites)
                .saveAndFlush(argThat(event -> event != null && "DECIDED".equals(event.getAction())));
        try {
            expect("POST", review(a) + "/decision", decision(a, "APPROVED"), bToken, 500);
        } finally {
            reset(auditWrites);
        }
        assertThat(expect("GET", review(a), null, bToken, 200).path("status").asText()).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM " + SCHEMA + ".knowledge_review_decision WHERE assignment_id=?", Long.class,
                UUID.fromString(a.path("id").asText()))).isZero();
    }

    @Test
    void K31_accountDisableCommittingFirstBlocksPreviouslyAuthenticatedDecision() throws Exception {
        var a = assigned();
        var e = Executors.newSingleThreadExecutor();
        try (var db = TestDatabaseGuard.connection(); var s = db.createStatement()) {
            db.setAutoCommit(false);
            s.setQueryTimeout(10);
            int blocker;
            try (var rs = s.executeQuery("SELECT pg_backend_pid()")) {
                rs.next();
                blocker = rs.getInt(1);
            }
            s.executeQuery("SELECT id FROM " + SCHEMA + ".app_user WHERE id=" + bProfile.path("userId").asLong()
                    + " FOR UPDATE").close();
            var result = e.submit(
                    () -> request("POST", review(a) + "/decision", decision(a, "APPROVED"), bToken).statusCode());
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            boolean waiting = false;
            while (System.nanoTime() < deadline) {
                waiting = Boolean.TRUE.equals(jdbc.queryForObject(
                        "SELECT EXISTS(SELECT FROM pg_stat_activity WHERE ?=ANY(pg_blocking_pids(pid)))", Boolean.class,
                        blocker));
                if (waiting) {
                    break;
                }
                Thread.sleep(20);
            }
            assertThat(waiting).isTrue();
            s.executeUpdate(
                    "UPDATE " + SCHEMA + ".app_user SET enabled=false WHERE id=" + bProfile.path("userId").asLong());
            db.commit();
            assertThat(result.get(15, TimeUnit.SECONDS)).isEqualTo(403);
        } finally {
            e.shutdownNow();
        }
    }

    @Test
    void K31_decisionLockingFirstCompletesBeforeConcurrentAccountDisable() throws Exception {
        var a = assigned();
        var reached = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var e = Executors.newFixedThreadPool(2);
        doAnswer(invocation -> {
            reached.countDown();
            if (!release.await(15, TimeUnit.SECONDS)) {
                throw new IllegalStateException("TEST barrier timeout");
            }
            return mockingDetails(decisionWrites).getMockCreationSettings().getDefaultAnswer().answer(invocation);
        }).when(decisionWrites).saveAndFlush(any(KnowledgeReviewDecision.class));
        try {
            var d = e.submit(
                    () -> request("POST", review(a) + "/decision", decision(a, "APPROVED"), bToken).statusCode());
            assertThat(reached.await(10, TimeUnit.SECONDS)).isTrue();
            var disabled = e.submit(() -> jdbc.update("UPDATE " + SCHEMA + ".app_user SET enabled=false WHERE id=?",
                    bProfile.path("userId").asLong()));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            boolean waiting = false;
            while (System.nanoTime() < deadline) {
                waiting = Boolean.TRUE.equals(jdbc.queryForObject(
                        "SELECT EXISTS(SELECT FROM pg_stat_activity WHERE cardinality(pg_blocking_pids(pid))>0 AND query LIKE ?)",
                        Boolean.class, "%UPDATE " + SCHEMA + ".app_user%"));
                if (waiting) {
                    break;
                }
                Thread.sleep(20);
            }
            assertThat(waiting).isTrue();
            release.countDown();
            assertThat(d.get(20, TimeUnit.SECONDS)).isEqualTo(200);
            assertThat(disabled.get(20, TimeUnit.SECONDS)).isEqualTo(1);
            expect("GET", review(a), null, bToken, 401);
            assertThat(expect("GET", review(a), null, adminToken, 200).path("decision").path("outcome").asText())
                    .isEqualTo("APPROVED");
        } finally {
            release.countDown();
            reset(decisionWrites);
            e.shutdownNow();
        }
    }

    Map<String, String> persistedHashes() {
        var result = new LinkedHashMap<String, String>();
        for (var table : List.of("app_user", "expert_profile", "expert_status_audit", "knowledge_source",
                "knowledge_source_revision", "knowledge_chunk_revision", "knowledge_audit_event",
                "knowledge_review_assignment", "knowledge_review_decision")) {
            result.put(table,
                    jdbc.queryForObject("SELECT md5(coalesce(jsonb_agg(to_jsonb(t) ORDER BY id)::text,'[]')) FROM "
                            + SCHEMA + "." + table + " t", String.class));
        }
        return result;
    }

    @Test
    void repeatedExpansionAfterCompletedReviewPreservesEverySnapshotAndHistoryRow() throws Exception {
        var a = assigned();
        var decided = decide(a, "APPROVED");
        var before = persistedHashes();
        try (var db = TestDatabaseGuard.connection(); var statement = db.createStatement()) {
            statement.execute(sql("knowledge-gov002.sql"));
            statement.execute(sql("knowledge-gov002.sql"));
        }
        assertThat(persistedHashes()).isEqualTo(before);
        assertThat(expect("GET", review(a), null, bToken, 200).path("decision")).isEqualTo(decided.path("decision"));
        EVIDENCE.add(Map.of("check", "repeated expansion preserves completed-review data", "before", before, "after",
                persistedHashes()));
    }

    @AfterEach
    void externalProvidersNeverCalled() {
        verifyNoInteractions(embeddings, chat, vectorStore, qdrant, notifications);
    }

    @AfterAll
    static void cleanup() throws Exception {
        Files.createDirectories(OUT);
        Files.writeString(OUT.resolve("http-evidence.json"),
                JSON.writerWithDefaultPrettyPrinter().writeValueAsString(EVIDENCE));
        try (var db = TestDatabaseGuard.connection(); var s = db.createStatement()) {
            if (!SCHEMA.matches("test_gov002_c_[a-f0-9]{32}")) {
                throw new IllegalStateException("Unsafe schema");
            }
            s.execute("DROP SCHEMA " + SCHEMA + " CASCADE");
        }
        Files.writeString(OUT.resolve("cleanup.txt"), "Dropped only " + SCHEMA
                + " from the separate local test database; development/shared DB unchanged.\n");
    }
}
