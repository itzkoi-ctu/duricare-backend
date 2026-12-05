package ctu.project.duricare.knowledge.governance;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.qdrant.client.QdrantClient;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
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
import ctu.project.duricare.notification.service.NotificationSender;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;
import ctu.project.duricare.weather.service.WeatherService;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.filter;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Real loopback HTTP, persisted synthetic accounts, explicit fixture expansion, guarded validate startup.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.profiles.active=local", "jwt.allow-ephemeral-key=true", "jwt.secret=", "admin.seed-enabled=false",
        "knowledge.ingest-on-startup=false", "iotlab.enabled=false", "agentic-alert.enabled=false",
        "source-identity.metadata-enabled=false", "source-identity.scoped-writer-enabled=false",
        "spring.sql.init.mode=never", "spring.ai.vectorstore.qdrant.initialize-schema=false",
        "spring.security.user.password=TEST-unused", "mqtt.broker-url=tcp://127.0.0.1:1", "mqtt.username=TEST",
        "mqtt.password=TEST", "mqtt.topic-filter=durian/+/sensors", "notification.telegram.bot-token=TEST",
        "notification.telegram.chat-id=TEST", "spring.ai.google.genai.api-key=TEST-placeholder",
        "spring.ai.google.genai.embedding.api-key=TEST-placeholder", "spring.ai.deepseek.api-key=TEST-placeholder",
        "spring.ai.vectorstore.qdrant.api-key=TEST-placeholder"})
@IsolatedDatabaseTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class GovernanceIdentityIntegrationTest {
    // Uses the existing guarded fixture namespace; never an existing/shared schema.
    static final String SCHEMA = "test_gov002_a_" + UUID.randomUUID().toString().replace("-", "");
    static final JsonMapper JSON = JsonMapper.builder().build();
    static final List<Map<String, Object>> EVIDENCE = new ArrayList<>();
    static final Path OUT = Path.of("target/gov-id-001/http", SCHEMA);
    static final String PASSWORD = "TEST-identity-only";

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
    PasswordEncoder passwords;
    @Autowired
    JwtService jwt;
    @Autowired
    JdbcTemplate jdbc;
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
    EmbeddingModel embeddings;
    @MockitoBean
    QdrantClient qdrant;

    final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    User admin, otherAdmin, owner, expert;
    Session adminSession;
    JsonNode profile;

    record Session(User user, String access, String refresh, String csrf) {
        @Override
        public String toString() {
            return "Session[credentials redacted]";
        }
    }

    @BeforeEach
    void fixtures() throws Exception {
        admin = account(Role.ADMIN, null);
        otherAdmin = account(Role.ADMIN, null);
        var farm = farms.saveAndFlush(Farm.builder().name("TEST-IDENTITY").build());
        owner = account(Role.OWNER, farm);
        adminSession = login(admin);
        profile = expect("POST", "/api/admin/experts", Map.of("email", email(), "initialPassword", PASSWORD, "fullName",
                "TEST identity expert", "specialties", "TEST synthetic"), adminSession, 201);
        profile = transition(profile, "verify");
        expert = users.findById(profile.path("userId").asLong()).orElseThrow();
        assertThat(expert.getId()).isNotEqualTo(profile.path("id").asLong());
        assertThat(owner.getId()).isNotEqualTo(farm.getId());
    }

    static String email() {
        return "test-identity-" + UUID.randomUUID() + "@example.invalid";
    }

    User account(Role role, Farm farm) {
        var user = new User();
        user.setEmail(email());
        user.setRole(role);
        user.setFarm(farm);
        user.setPasswordHash(passwords.encode(PASSWORD));
        return users.saveAndFlush(user);
    }

    HttpResponse<String> raw(String method, String path, Object body, Session session, String cookies, String csrf)
            throws Exception {
        var b = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(30));
        if (session != null) {
            b.header("Authorization", "Bearer " + session.access());
        }
        if (cookies != null) {
            b.header("Cookie", cookies);
        }
        if (csrf != null) {
            b.header("X-XSRF-TOKEN", csrf);
        }
        if (body != null) {
            b.header("Content-Type", "application/json");
        }
        var response = http.send(
                b.method(method,
                        body == null
                                ? HttpRequest.BodyPublishers.noBody()
                                : HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        JsonNode safe = JSON.readTree(response.body().isBlank() ? "null" : response.body());
        // Never retain token/cookie/password values, even from synthetic authentication responses.
        if (safe instanceof ObjectNode object) {
            safe = object.deepCopy();
            for (String key : List.of("accessToken", "token")) {
                if (safe.has(key)) {
                    ((ObjectNode) safe).put(key, "[REDACTED]");
                }
            }
        }
        EVIDENCE.add(Map.of("method", method, "path", path, "status", response.statusCode(), "response", safe));
        return response;
    }

    JsonNode status(HttpResponse<String> r, int expected) {
        assertThat(r.statusCode()).as("HTTP status (response body intentionally omitted for credential safety)")
                .isEqualTo(expected);
        return JSON.readTree(r.body().isBlank() ? "null" : r.body());
    }

    JsonNode expect(String method, String path, Object body, Session session, int expected) throws Exception {
        return status(raw(method, path, body, session, null, null), expected);
    }

    static String cookie(HttpResponse<String> r, String name) {
        return r.headers().allValues("Set-Cookie").stream().filter(s -> s.startsWith(name + "="))
                .map(s -> s.substring(name.length() + 1, s.indexOf(';'))).findFirst().orElseThrow();
    }

    Session login(User user) throws Exception {
        var response = raw("POST", "/api/auth/login", Map.of("email", user.getEmail(), "password", PASSWORD), null,
                null, null);
        var body = status(response, 200);
        assertThat(body.propertyNames()).containsExactlyInAnyOrder("accessToken", "user");
        assertSummary(body.path("user"), user);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        assertThat(response.headers().allValues("Set-Cookie")).anySatisfy(c -> {
            assertThat(c).startsWith("refreshToken=").contains("HttpOnly", "Path=/api/auth", "SameSite=Lax");
        });
        return new Session(user, body.path("accessToken").asText(), cookie(response, "refreshToken"),
                cookie(response, "XSRF-TOKEN"));
    }

    void assertSummary(JsonNode summary, User user) {
        assertThat(summary.propertyNames()).containsExactlyInAnyOrder("id", "email", "role", "farmId");
        assertThat(summary.path("id").isIntegralNumber()).isTrue();
        assertThat(summary.path("id").asLong()).isPositive().isEqualTo(user.getId());
        assertThat(summary.path("email").asText()).isEqualTo(user.getEmail());
        assertThat(summary.path("role").asText()).isEqualTo(user.getRole().name());
        if (user.getFarmId() == null) {
            assertThat(summary.path("farmId").isNull()).isTrue();
        } else {
            assertThat(summary.path("farmId").asLong()).isEqualTo(user.getFarmId());
        }
        assertThat(jdbc.queryForObject("SELECT id FROM " + SCHEMA + ".app_user WHERE email=?", Long.class,
                user.getEmail())).isEqualTo(summary.path("id").asLong());
    }

    JsonNode transition(JsonNode p, String operation) throws Exception {
        return expect("POST", "/api/admin/experts/" + p.path("id").asLong() + "/" + operation,
                Map.of("version", p.path("version").asLong(), "reason", "TEST identity fixture"), adminSession, 200);
    }

    ObjectNode draft() {
        var b = JSON.createObjectNode();
        var m = b.putObject("metadata");
        m.put("title", "TEST identity source");
        m.put("authors", "TEST synthetic");
        m.put("sourceType", "OTHER");
        m.put("evidenceReference", "TEST fixture");
        m.put("provenanceNotes", "TEST only");
        m.put("proposedTier", "UNKNOWN");
        var c = b.putArray("chunks").addObject();
        c.put("title", "TEST chunk");
        c.put("topic", "GENERAL");
        c.putNull("stage");
        c.put("content", "TEST content");
        c.put("originalExcerpt", "TEST excerpt");
        c.put("locator", "TEST section");
        return b;
    }

    ObjectNode saving(JsonNode revision) {
        var b = JSON.createObjectNode();
        b.put("version", revision.path("version").asLong());
        b.set("metadata", revision.path("metadata"));
        var c = b.putArray("chunks");
        for (var chunk : revision.path("chunks")) {
            var input = c.addObject();
            for (String k : List.of("chunkId", "title", "topic", "stage", "content", "originalExcerpt", "locator",
                    "applicabilityNotes", "measurementNotes")) {
                input.set(k, chunk.path(k));
            }
        }
        return b;
    }

    String revisionPath(JsonNode revision) {
        return "/api/knowledge/revisions/" + revision.path("id").asText();
    }

    String sourcePath(JsonNode created) {
        return "/api/knowledge/sources/" + created.path("source").path("id").asText();
    }

    Map<String, List<String>> persistedWorkflow() {
        var snapshot = new LinkedHashMap<String, List<String>>();
        for (String table : List.of("knowledge_source", "knowledge_source_revision", "knowledge_chunk_revision",
                "knowledge_audit_event", "knowledge_review_assignment", "knowledge_review_decision")) {
            snapshot.put(table, jdbc.queryForList(
                    "SELECT to_jsonb(t)::text FROM " + SCHEMA + "." + table + " t ORDER BY id", String.class));
        }
        return snapshot;
    }

    void audit(JsonNode created, long actor, String... actions) {
        var id = UUID.fromString(created.path("source").path("id").asText());
        var actual = jdbc.queryForList("SELECT action FROM " + SCHEMA + ".knowledge_audit_event WHERE source_id=?",
                String.class, id);
        assertThat(actual).containsExactlyInAnyOrder(actions);
        assertThat(jdbc.queryForList(
                "SELECT DISTINCT actor_user_id FROM " + SCHEMA + ".knowledge_audit_event WHERE source_id=?", Long.class,
                id)).containsExactly(actor);
        EVIDENCE.add(Map.of("dbAssertion", "source owner and all atomic audit actors", "sourceId", id.toString(),
                "actorUserId", actor, "actions", List.of(actions)));
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void ID02_loginAndMeReturnTheSamePersistedIdentityForEveryRole(Role role) throws Exception {
        User user = switch (role) {
            case ADMIN -> admin;
            case OWNER -> owner;
            case EXPERT -> expert;
        };
        var session = login(user);
        var response = raw("GET", "/api/auth/me", null, session, null, null);
        assertSummary(status(response, 200), user);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        assertThat(jwt.validateAccessToken(session.access())).doesNotContainKeys("id", "userId", "ownerUserId");
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void ID03_refreshIsTokenOnlyRotatesAndMeKeepsAccountIdentity(Role role) throws Exception {
        User user = switch (role) {
            case ADMIN -> admin;
            case OWNER -> owner;
            case EXPERT -> expert;
        };
        var session = login(user);
        String cookies = "refreshToken=" + session.refresh() + "; XSRF-TOKEN=" + session.csrf();
        status(raw("POST", "/api/auth/refresh", null, null, cookies, null), 403);
        var response = raw("POST", "/api/auth/refresh", null, null, cookies, session.csrf());
        var refreshed = status(response, 200);
        assertThat(refreshed.propertyNames()).containsExactly("accessToken");
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        String replacement = cookie(response, "refreshToken");
        assertThat(replacement.equals(session.refresh())).isFalse();
        assertThat(jdbc.queryForObject("SELECT revoked FROM " + SCHEMA + ".refresh_token WHERE token_hash=?",
                Boolean.class, jwt.hashRefreshToken(session.refresh()))).isTrue();
        assertThat(jdbc.queryForObject("SELECT revoked FROM " + SCHEMA + ".refresh_token WHERE token_hash=?",
                Boolean.class, jwt.hashRefreshToken(replacement))).isFalse();
        assertThat(jdbc.queryForObject(
                "SELECT a.family_id=b.family_id AND a.expires_at=b.expires_at AND a.user_id=b.user_id FROM " + SCHEMA
                        + ".refresh_token a CROSS JOIN " + SCHEMA
                        + ".refresh_token b WHERE a.token_hash=? AND b.token_hash=?",
                Boolean.class, jwt.hashRefreshToken(session.refresh()), jwt.hashRefreshToken(replacement))).isTrue();
        var rotated = new Session(user, refreshed.path("accessToken").asText(), replacement, session.csrf());
        assertSummary(expect("GET", "/api/auth/me", null, rotated, 200), user);
        status(raw("POST", "/api/auth/refresh", null, null, cookies, session.csrf()), 401);
        status(raw("POST", "/api/auth/refresh", null, null,
                "refreshToken=" + replacement + "; XSRF-TOKEN=" + session.csrf(), session.csrf()), 401);
    }

    @Test
    void ID04_disabledAnonymousAndStaleSessionsExposeNoIdentity() throws Exception {
        assertThat(expect("GET", "/api/auth/me", null, null, 401))
                .isEqualTo(JSON.readTree("{\"error\":\"unauthorized\"}"));
        var disabled = login(otherAdmin);
        otherAdmin.setEnabled(false);
        users.saveAndFlush(otherAdmin);
        expect("POST", "/api/auth/login", Map.of("email", otherAdmin.getEmail(), "password", PASSWORD), null, 401);
        var denied = expect("GET", "/api/auth/me", null, disabled, 401);
        assertThat(denied.propertyNames()).containsExactly("error");
        var refresh = status(
                raw("POST", "/api/auth/refresh", null, null,
                        "refreshToken=" + disabled.refresh() + "; XSRF-TOKEN=" + disabled.csrf(), disabled.csrf()),
                401);
        assertThat(refresh.propertyNames()).containsExactly("message");
        var stale = login(owner);
        owner.setFarm(farms.saveAndFlush(Farm.builder().name("TEST-NEW-SCOPE").build()));
        users.saveAndFlush(owner);
        assertThat(expect("GET", "/api/auth/me", null, stale, 401).propertyNames()).containsExactly("error");
        var staleRole = login(admin);
        admin.setRole(Role.EXPERT);
        users.saveAndFlush(admin);
        assertThat(expect("GET", "/api/auth/me", null, staleRole, 401).propertyNames()).containsExactly("error");
        var invalid = new Session(expert, "TEST-invalid-token", "", "");
        expect("GET", "/api/auth/me", null, invalid, 401);
    }

    @Test
    void ID05_spoofedIdentityCannotSelectAccountOrGovernanceActor() throws Exception {
        var body = Map.of("email", expert.getEmail(), "password", PASSWORD, "id", admin.getId(), "userId",
                admin.getId(), "role", "ADMIN");
        // Existing auth JSON configuration ignores unknown login fields; do not change its parser contract.
        var response = status(raw("POST", "/api/auth/login", body, null, null, null), 200);
        assertSummary(response.path("user"), expert);
        var session = login(expert);
        assertSummary(
                expect("GET", "/api/auth/me?id=" + admin.getId() + "&userId=" + admin.getId(), null, session, 200),
                expert);
        var before = persistedWorkflow();
        var source = draft();
        source.put("ownerUserId", admin.getId());
        expect("POST", "/api/knowledge/sources", source, session, 400);
        assertThat(persistedWorkflow()).isEqualTo(before);
        var created = expect("POST", "/api/knowledge/sources?userId=" + admin.getId(), draft(), session, 201);
        assertThat(created.path("source").path("ownerUserId").asLong()).isEqualTo(expert.getId());
        audit(created, expert.getId(), "SOURCE_CREATED");
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ADMIN", "EXPERT"})
    void ID06_ID08_actualOwnerIdentitySupportsSubmitWithdrawAndNextRevision(Role role) throws Exception {
        var session = login(role == Role.ADMIN ? admin : expert);
        var me = expect("GET", "/api/auth/me", null, session, 200);
        var created = expect("POST", "/api/knowledge/sources", draft(), session, 201);
        long actor = me.path("id").asLong();
        assertThat(created.path("source").path("ownerUserId").asLong()).isEqualTo(actor);
        assertThat(created.path("source").propertyNames()).doesNotContain("isOwner", "canManage", "canSubmit");
        var r = created.path("revision");
        var submitted = expect("POST", revisionPath(r) + "/submit", Map.of("version", r.path("version").asLong()),
                session, 200);
        assertThat(submitted.path("status").asText()).isEqualTo("SUBMITTED");
        assertThat(jdbc.queryForObject("SELECT submitted_by FROM " + SCHEMA + ".knowledge_source_revision WHERE id=?",
                Long.class, UUID.fromString(r.path("id").asText()))).isEqualTo(actor);
        var withdrawn = expect("POST", revisionPath(r) + "/withdraw",
                Map.of("version", submitted.path("version").asLong(), "reason", "TEST withdraw"), session, 200);
        assertThat(withdrawn.path("status").asText()).isEqualTo("WITHDRAWN");
        // Compare database-read snapshots across cloning; PostgreSQL persists microsecond timestamp precision.
        var persistedWithdrawn = expect("GET", revisionPath(r), null, session, 200);
        var next = expect("POST", sourcePath(created) + "/revisions", Map.of("baseRevisionId",
                withdrawn.path("id").asText(), "baseVersion", withdrawn.path("version").asLong()), session, 201);
        assertThat(next.path("status").asText()).isEqualTo("DRAFT");
        assertThat(next.path("revisionNumber").asLong()).isEqualTo(2);
        assertThat(next.path("baseRevisionId")).isEqualTo(r.path("id"));
        assertThat(next.path("chunks").get(0).path("chunkId")).isEqualTo(r.path("chunks").get(0).path("chunkId"));
        assertThat(expect("GET", revisionPath(r), null, session, 200)).isEqualTo(persistedWithdrawn);
        audit(created, actor, "SOURCE_CREATED", "SUBMITTED", "WITHDRAWN", "REVISION_CREATED");
        assertThat(expect("GET", sourcePath(created) + "/history", null, session, 200).path("totalElements").asLong())
                .isEqualTo(4);
    }

    @Test
    void ID07_anotherAdminReadsButCannotMutateOrWithdrawTheOwnersSource() throws Exception {
        var created = expect("POST", "/api/knowledge/sources", draft(), adminSession, 201);
        var other = login(otherAdmin);
        var r = created.path("revision");
        assertThat(expect("GET", sourcePath(created), null, other, 200).path("ownerUserId").asLong())
                .isEqualTo(admin.getId());
        var before = persistedWorkflow();
        expect("PUT", revisionPath(r), saving(r), other, 403);
        expect("POST", revisionPath(r) + "/submit", Map.of("version", r.path("version").asLong()), other, 403);
        assertThat(persistedWorkflow()).isEqualTo(before);
        var submitted = expect("POST", revisionPath(r) + "/submit", Map.of("version", r.path("version").asLong()),
                adminSession, 200);
        before = persistedWorkflow();
        expect("POST", revisionPath(r) + "/withdraw",
                Map.of("version", submitted.path("version").asLong(), "reason", "TEST forbidden"), other, 403);
        assertThat(persistedWorkflow()).isEqualTo(before);
        var withdrawn = expect("POST", revisionPath(r) + "/withdraw",
                Map.of("version", submitted.path("version").asLong(), "reason", "TEST owner"), adminSession, 200);
        before = persistedWorkflow();
        expect("POST", sourcePath(created) + "/revisions", Map.of("baseRevisionId", withdrawn.path("id").asText(),
                "baseVersion", withdrawn.path("version").asLong()), other, 403);
        assertThat(persistedWorkflow()).isEqualTo(before);
        audit(created, admin.getId(), "SOURCE_CREATED", "SUBMITTED", "WITHDRAWN");
    }

    @ParameterizedTest
    @ValueSource(strings = {"PENDING", "SUSPENDED"})
    void ID08_restrictedExpertKeepsOwnReadButEveryAuthorMutationLeavesWorkflowUnchanged(String state) throws Exception {
        var session = login(expert);
        var created = expect("POST", "/api/knowledge/sources", draft(), session, 201);
        var r = created.path("revision");
        if (state.equals("SUSPENDED")) {
            transition(profile, "suspend");
        } else {
            // Historical contribution owned by a now-PENDING account; no production status operation is invented.
            jdbc.update("UPDATE " + SCHEMA + ".expert_profile SET verification_status='PENDING' WHERE user_id=?",
                    expert.getId());
        }
        assertSummary(expect("GET", "/api/auth/me", null, session, 200), expert);
        expect("GET", sourcePath(created), null, session, 200);
        expect("GET", sourcePath(created) + "/history", null, session, 200);
        var before = persistedWorkflow();
        expect("POST", "/api/knowledge/sources", draft(), session, 403);
        expect("PUT", revisionPath(r), saving(r), session, 403);
        expect("POST", revisionPath(r) + "/submit", Map.of("version", r.path("version").asLong()), session, 403);
        expect("POST", revisionPath(r) + "/withdraw", Map.of("version", r.path("version").asLong(), "reason", "TEST"),
                session, 403);
        expect("POST", sourcePath(created) + "/revisions",
                Map.of("baseRevisionId", r.path("id").asText(), "baseVersion", r.path("version").asLong()), session,
                403);
        assertThat(persistedWorkflow()).isEqualTo(before);
    }

    @Test
    void ID08_outsiderExpertCannotUseTheirOwnIdentityForAnotherSource() throws Exception {
        var created = expect("POST", "/api/knowledge/sources", draft(), adminSession, 201);
        var r = created.path("revision");
        var outsider = login(expert);
        var before = persistedWorkflow();
        for (String path : List.of(sourcePath(created), revisionPath(r), sourcePath(created) + "/history")) {
            expect("GET", path, null, outsider, 404);
        }
        expect("PUT", revisionPath(r), saving(r), outsider, 404);
        expect("POST", revisionPath(r) + "/submit", Map.of("version", r.path("version").asLong()), outsider, 404);
        assertThat(persistedWorkflow()).isEqualTo(before);
    }

    @AfterEach
    void noExternalProcessing() {
        verifyNoInteractions(chat, embeddings, vectorStore, qdrant, notifications, weather);
    }

    @AfterAll
    static void cleanup() throws Exception {
        Files.createDirectories(OUT);
        Files.writeString(OUT.resolve("http-evidence.json"),
                JSON.writerWithDefaultPrettyPrinter().writeValueAsString(EVIDENCE));
        try (var db = TestDatabaseGuard.connection(); var s = db.createStatement()) {
            if (!SCHEMA.matches("test_gov002_a_[a-f0-9]{32}")) {
                throw new IllegalStateException("Unsafe fixture schema");
            }
            s.execute("DROP SCHEMA " + SCHEMA + " CASCADE");
        }
        Files.writeString(OUT.resolve("cleanup.txt"),
                "Dropped only synthetic schema " + SCHEMA + " from guarded disposable PostgreSQL.\n");
    }
}
