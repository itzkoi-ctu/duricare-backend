package ctu.project.duricare.identity.expert;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import io.qdrant.client.QdrantClient;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.repository.FarmRepository;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.dto.LoginRequest;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.exception.AuthFailure;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.expert.dto.ExpertDtos;
import ctu.project.duricare.identity.expert.repository.ExpertProfileRepository;
import ctu.project.duricare.identity.expert.service.ExpertAuthorization;
import ctu.project.duricare.identity.expert.service.IExpertService;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.identity.security.JwtAuthenticationFilter;
import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.identity.service.AuthService;
import ctu.project.duricare.notification.service.NotificationSender;
import ctu.project.duricare.testing.HistoricalJpaFixture;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;
import ctu.project.duricare.weather.service.WeatherService;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.matches;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, properties = {"server.port=6769",
        "spring.profiles.active=local", "jwt.allow-ephemeral-key=true", "server.address=127.0.0.1",
        "admin.seed-enabled=false", "knowledge.ingest-on-startup=false",
        "spring.ai.vectorstore.qdrant.initialize-schema=false", "iotlab.enabled=false",
        "agentic-alert.initial-delay-ms=86400000", "refresh-token-cleanup.initial-delay-ms=86400000",
        "iotlab.run-log-prune-initial-delay-ms=86400000", "cors.allowed-origins=http://localhost:5176",
        "spring.security.user.password=TEST-unused-password"})
@IsolatedDatabaseTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ExpertPhase1AIntegrationTest {
    // Explicit historical schema fixture only; no application/runtime bypass flag.
    static final String SCHEMA = "test_expert_" + UUID.randomUUID().toString().replace("-", "");
    static final JsonMapper JSON = JsonMapper.builder().build();
    static final List<Map<String, Object>> EVIDENCE = new ArrayList<>();
    static final Path OUT = Path.of("verification/expert-phase1a");

    static String upgrade() throws Exception {
        return new String(
                Objects.requireNonNull(ExpertPhase1AIntegrationTest.class.getResourceAsStream("/db/expert-phase1a.sql"))
                        .readAllBytes(),
                StandardCharsets.UTF_8).replace("\r\n", "\n").replace("__SCHEMA__", SCHEMA);
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) throws Exception {
        try (var db = TestDatabaseGuard.connection(); var s = db.createStatement()) {
            s.execute("CREATE SCHEMA " + SCHEMA);
            s.execute("CREATE TABLE " + SCHEMA
                    + ".app_user (id bigint generated by default as identity primary key, email varchar(254) not null unique, password_hash varchar(100) not null, role varchar(16) not null, farm_id bigint, created_at timestamptz not null, enabled boolean not null default true, CONSTRAINT app_user_check CHECK ((role='ADMIN' and farm_id is null) or (role='OWNER' and farm_id is not null)), CONSTRAINT app_user_role_check CHECK (role in ('ADMIN','OWNER')))");
            s.execute("INSERT INTO " + SCHEMA
                    + ".app_user(email,password_hash,role,created_at) VALUES ('test-legacy@example.invalid','TEST-legacy-hash','ADMIN',now())");
            s.execute(upgrade());
            s.execute(upgrade()); // Explicit upgrade must be repeatable.
        }
        HistoricalJpaFixture.model(SCHEMA, false);
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> SCHEMA);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @Autowired
    UserRepository users;
    @Autowired
    ExpertProfileRepository profiles;
    @Autowired
    IExpertService experts;
    @Autowired
    ExpertAuthorization authorization;
    @Autowired
    CurrentUserContext context;
    @Autowired
    JwtService jwt;
    @Autowired
    AuthService auth;
    @Autowired
    PasswordEncoder encoder;
    @Autowired
    FarmRepository farms;
    @Autowired
    ZoneRepository zones;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    PlatformTransactionManager transactions;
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
    User admin, owner;
    Farm farm, otherFarm;
    Zone zone, otherZone;
    String adminBearer, ownerBearer, password;
    final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    @BeforeEach
    void fixtures() {
        password = UUID.randomUUID().toString();
        String suffix = UUID.randomUUID().toString();
        farm = farms.saveAndFlush(Farm.builder().name("TEST-EXPERT-own-" + suffix).build());
        otherFarm = farms.saveAndFlush(Farm.builder().name("TEST-EXPERT-other-" + suffix).build());
        zone = zones.saveAndFlush(Zone.builder().code("TEST-EXPERT-own-" + suffix).farm(farm).build());
        otherZone = zones.saveAndFlush(Zone.builder().code("TEST-EXPERT-other-" + suffix).farm(otherFarm).build());
        admin = account("test-admin-" + suffix + "@example.invalid", Role.ADMIN, null);
        owner = account("test-owner-" + suffix + "@example.invalid", Role.OWNER, farm);
        adminBearer = jwt.generateAccessToken(admin);
        ownerBearer = jwt.generateAccessToken(owner);
    }

    User account(String email, Role role, Farm scope) {
        var u = new User();
        u.setEmail(email);
        u.setRole(role);
        u.setFarm(scope);
        u.setPasswordHash(encoder.encode(password));
        return users.saveAndFlush(u);
    }

    HttpResponse<String> request(String method, String path, Object body, String token) throws Exception {
        var b = HttpRequest.newBuilder(URI.create("http://localhost:6769" + path)).timeout(Duration.ofSeconds(30));
        if (token != null) {
            b.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            b.header("Content-Type", "application/json");
        }
        var r = http.send(
                b.method(method,
                        body == null
                                ? HttpRequest.BodyPublishers.noBody()
                                : HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        Object response = r.body();
        if (!r.body().isBlank()) {
            try {
                var safe = JSON.readTree(r.body()).deepCopy();
                if (safe instanceof ObjectNode object) {
                    object.remove("accessToken");
                    object.remove("token"); // CSRF nonce is also omitted from saved evidence.
                }
                response = safe;
            } catch (RuntimeException ignored) {
                response = "[non-JSON response omitted]";
            }
        }
        synchronized (EVIDENCE) {
            EVIDENCE.add(Map.of("method", method, "path", path, "authorization",
                    token == null ? "none" : "Bearer [REDACTED]", "status", r.statusCode(), "response", response));
        }
        return r;
    }

    Map<String, Object> createBody(String email, String name) {
        return Map.of("email", email, "initialPassword", password, "fullName", name, "affiliation",
                "Trường Đại học Cần Thơ", "specialties", "Sinh lý cây sầu riêng; dinh dưỡng và đất");
    }

    JsonNode create() throws Exception {
        var response = request("POST", "/api/admin/experts",
                createBody("test-expert-" + UUID.randomUUID() + "@example.invalid", "TEST-Nguyễn Minh An"),
                adminBearer);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        assertThat(response.body()).doesNotContain("password", "passwordHash", "initialPassword", password);
        return JSON.readTree(response.body());
    }

    String token(JsonNode profile) {
        return jwt.generateAccessToken(users.findById(profile.path("userId").asLong()).orElseThrow());
    }

    JsonNode transition(JsonNode profile, String operation) throws Exception {
        var response = request(
                "POST", "/api/admin/experts/" + profile.path("id").asLong() + "/" + operation, Map.of("version",
                        profile.path("version").asLong(), "reason", "TEST-evidence reviewed by pilot administrator"),
                adminBearer);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return JSON.readTree(response.body());
    }

    @Test
    @Order(1)
    void livePilotFlowProvesPendingVerifiedSuspendedSameTokenAndOperationalIsolation() throws Exception {
        var profile = create();
        assertThat(profile.path("verificationStatus").asText()).isEqualTo("PENDING");
        var login = request("POST", "/api/auth/login",
                Map.of("email", profile.path("email").asText(), "password", password), null);
        assertThat(login.statusCode()).isEqualTo(200);
        String issued = JSON.readTree(login.body()).path("accessToken").asText();
        assertThat(request("GET", "/api/expert/profile", null, issued).statusCode()).isEqualTo(200);
        for (String path : List.of("/api/overview", "/api/zones", "/api/zones/" + zone.getId(),
                "/api/zones/by-code/" + zone.getCode(), "/api/zones/" + zone.getCode() + "/sensors",
                "/api/zones/" + zone.getCode() + "/sensors/TEMPERATURE/latest",
                "/api/zones/" + zone.getCode() + "/analytics/moisture-trend", "/api/care-logs", "/api/care-logs/1",
                "/api/alerts", "/api/zones/" + zone.getCode() + "/alerts", "/api/farms", "/api/trees",
                "/api/agent/conversations", "/api/agent/conversations/" + UUID.randomUUID() + "/messages",
                "/api/admin/experts")) {
            assertThat(request("GET", path, null, issued).statusCode()).as(path).isEqualTo(403);
        }
        assertThat(request("POST", "/api/agent/ask", Map.of("question", "Read my farm"), issued).statusCode())
                .isEqualTo(403);
        assertThat(request("DELETE", "/api/agent/conversations/" + UUID.randomUUID(), null, issued).statusCode())
                .isEqualTo(403);
        assertThat(request("PATCH", "/api/trees/1/growth-stage", Map.of("growthStage", "RA_HOA"), issued).statusCode())
                .isEqualTo(403);
        assertReviewDenied(issued);
        profile = transition(profile, "verify");
        assertThat(profile.path("verificationStatus").asText()).isEqualTo("VERIFIED");
        requireReview(issued);
        profile = transition(profile, "suspend");
        assertThat(profile.path("verificationStatus").asText()).isEqualTo("SUSPENDED");
        assertThat(JSON.readTree(request("GET", "/api/expert/profile", null, issued).body()).path("verificationStatus")
                .asText()).isEqualTo("SUSPENDED");
        assertReviewDenied(issued); // Same token generated before verification, no dummy endpoint.
        profile = transition(profile, "verify");
        requireReview(issued);
        var audit = jdbc
                .queryForList("select action,previous_status,new_status,actor_user_id,target_user_id,reason from "
                        + SCHEMA + ".expert_status_audit where profile_id=? order by id", profile.path("id").asLong());
        assertThat(audit).hasSize(3);
        assertThat(audit.stream().map(a -> a.get("action"))).containsExactly("VERIFY", "SUSPEND", "REINSTATE");
        assertThat(audit).allSatisfy(a -> assertThat(a.get("actor_user_id")).isEqualTo(admin.getId()));
        EVIDENCE.add(Map.of("audit", audit));
    }

    void requireReview(String access) throws Exception {
        var req = new MockHttpServletRequest();
        req.addHeader("Authorization", "Bearer " + access);
        var res = new MockHttpServletResponse();
        try {
            new JwtAuthenticationFilter(jwt, users).doFilter(req, res, (r, s) -> authorization.requireVerifiedExpert());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    void assertReviewDenied(String access) {
        assertThatThrownBy(() -> requireReview(access)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    @Order(2)
    void managementIsAdminOnlyAndSelfProfileCannotSelectAnotherAccount() throws Exception {
        var first = create();
        var second = create();
        String expert = token(first);
        for (String bearer : List.of(expert, ownerBearer)) {
            for (String path : List.of("/api/admin/experts", "/api/admin/experts/" + first.path("id").asLong())) {
                assertThat(request("GET", path, null, bearer).statusCode()).isEqualTo(403);
            }
            assertThat(request("POST", "/api/admin/experts", createBody("test-denied@example.invalid", "TEST-denied"),
                    bearer).statusCode()).isEqualTo(403);
            for (String op : List.of("verify", "suspend")) {
                assertThat(request("POST", "/api/admin/experts/" + first.path("id").asLong() + "/" + op,
                        Map.of("version", 0, "reason", "TEST-denied"), bearer).statusCode()).isEqualTo(403);
            }
        }
        var self = request("GET", "/api/expert/profile?userId=" + second.path("userId").asLong(), null, expert);
        assertThat(JSON.readTree(self.body()).path("id").asLong()).isEqualTo(first.path("id").asLong());
        assertThat(request("GET", "/api/expert/profile/" + second.path("userId").asLong(), null, expert).statusCode())
                .isEqualTo(404);
        assertThat(request("GET", "/api/expert/profile", null, adminBearer).statusCode()).isEqualTo(403);
        assertThat(request("GET", "/api/expert/profile", null, ownerBearer).statusCode()).isEqualTo(403);
        assertThat(request("GET", "/api/expert/profile", null, null).statusCode()).isEqualTo(401);
        assertThat(request("GET", "/api/admin/experts", null, null).statusCode()).isEqualTo(401);
        var page = request("GET", "/api/admin/experts?page=0&size=1", null, adminBearer);
        assertThat(JSON.readTree(page.body()).path("content")).hasSize(1);
        assertThat(request("GET", "/api/admin/experts/" + first.path("id").asLong(), null, adminBearer).statusCode())
                .isEqualTo(200);
        assertThat(request("GET", "/api/admin/experts?size=101", null, adminBearer).statusCode()).isEqualTo(400);
    }

    @Test
    @Order(3)
    void duplicateNormalizedEmailAndInvalidRequestsAreRejectedWithoutCredentialDisclosure() throws Exception {
        var p = create();
        var duplicate = request("POST", "/api/admin/experts",
                createBody(p.path("email").asText().toUpperCase(Locale.ROOT), "TEST-duplicate"), adminBearer);
        assertThat(duplicate.statusCode()).isEqualTo(409);
        assertThat(duplicate.body()).doesNotContain(password, "passwordHash");
        var body = new HashMap<>(createBody("invalid-email", "TEST-invalid"));
        assertThat(request("POST", "/api/admin/experts", body, adminBearer).statusCode()).isEqualTo(400);
        body.put("email", "test-short-" + UUID.randomUUID() + "@example.invalid");
        body.put("initialPassword", "short");
        assertThat(request("POST", "/api/admin/experts", body, adminBearer).statusCode()).isEqualTo(400);
        var injected = new HashMap<>(
                createBody("test-fixed-role-" + UUID.randomUUID() + "@example.invalid", "TEST-fixed"));
        injected.put("role", "ADMIN");
        injected.put("farmId", farm.getId());
        var r = request("POST", "/api/admin/experts", injected, adminBearer);
        assertThat(r.statusCode()).isIn(201, 400);
        if (r.statusCode() == 201) {
            var u = users.findById(JSON.readTree(r.body()).path("userId").asLong()).orElseThrow();
            assertThat(u.getRole()).isEqualTo(Role.EXPERT);
            assertThat(u.getFarmId()).isNull();
        }
    }

    @Test
    @Order(4)
    void utf8PasswordBoundaryAndOversizeInputNeverDiscloseCredentials() throws Exception {
        String email = "test-byte-limit-" + UUID.randomUUID() + "@example.invalid";
        var body = new HashMap<>(createBody(email, "TEST-byte-limit"));
        String tooManyBytes = "é".repeat(37);
        body.put("initialPassword", tooManyBytes);
        var rejected = request("POST", "/api/admin/experts", body, adminBearer);
        assertThat(rejected.statusCode()).isEqualTo(400);
        assertThat(rejected.body()).doesNotContain(tooManyBytes, "passwordHash");
        assertThat(users.findByEmail(email)).isEmpty();
        body.put("initialPassword", "é".repeat(36));
        assertThat(request("POST", "/api/admin/experts", body, adminBearer).statusCode()).isEqualTo(201);
        body.put("email", "test-size-limit-" + UUID.randomUUID() + "@example.invalid");
        String tooLong = "z".repeat(73);
        body.put("initialPassword", tooLong);
        var invalid = request("POST", "/api/admin/experts", body, adminBearer);
        assertThat(invalid.statusCode()).isEqualTo(400);
        assertThat(invalid.body()).doesNotContain(tooLong, "passwordHash");
    }

    @Test
    @Order(4)
    void missingOwnProfileAndUnknownAdminTargetFailClosed() throws Exception {
        var p = create();
        String access = token(p);
        profiles.deleteById(p.path("id").asLong());
        assertThat(request("GET", "/api/expert/profile", null, access).statusCode()).isEqualTo(403);
        assertThat(request("GET", "/api/admin/experts/9223372036854775807", null, adminBearer).statusCode())
                .isEqualTo(404);
        assertThat(request("POST", "/api/admin/experts/9223372036854775807/verify",
                Map.of("version", 0, "reason", "TEST-missing"), adminBearer).statusCode()).isEqualTo(404);
    }

    @Test
    @Order(4)
    void concurrentNormalizedEmailProvisioningHasOneAccountAndOneProfile() throws Exception {
        String email = "test-concurrent-" + UUID.randomUUID() + "@example.invalid";
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> {
                start.await();
                return request("POST", "/api/admin/experts", createBody(email, "TEST-concurrent"), adminBearer)
                        .statusCode();
            });
            var second = pool.submit(() -> {
                start.await();
                return request("POST", "/api/admin/experts",
                        createBody(email.toUpperCase(Locale.ROOT), "TEST-concurrent"), adminBearer).statusCode();
            });
            start.countDown();
            assertThat(List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(201, 409);
        } finally {
            pool.shutdownNow();
        }
        var account = users.findByEmail(email).orElseThrow();
        assertThat(profiles.findByUser_Id(account.getId())).isPresent();
        assertThat(jdbc.queryForObject("select count(*) from " + SCHEMA + ".app_user where lower(btrim(email))=?",
                Long.class, email)).isEqualTo(1);
    }

    @Test
    @Order(4)
    void malformedJsonReturns400WithoutEchoingCredentialText() throws Exception {
        String malformed = "{\"email\":\"test-malformed@example.invalid\",\"initialPassword\":\"" + password + "\",";
        var response = http.send(
                HttpRequest.newBuilder(URI.create("http://localhost:6769/api/admin/experts"))
                        .header("Authorization", "Bearer " + adminBearer).header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(malformed)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.body()).doesNotContain(password, "passwordHash");
        assertThat(users.findByEmail("test-malformed@example.invalid")).isEmpty();
        EVIDENCE.add(
                Map.of("method", "POST", "path", "/api/admin/experts", "request", "[malformed synthetic body omitted]",
                        "status", response.statusCode(), "response", JSON.readTree(response.body())));
    }

    @Test
    @Order(4)
    void everyExpertStatusRemainsDeniedOperationalReadsAndAiRequests() throws Exception {
        var profile = create();
        String access = token(profile);
        for (String operation : List.of("pending", "verify", "suspend")) {
            if (!operation.equals("pending")) {
                profile = transition(profile, operation);
            }
            assertThat(request("GET", "/api/overview?farmId=" + farm.getId(), null, access).statusCode())
                    .isEqualTo(403);
            assertThat(request("GET", "/api/zones/" + zone.getCode() + "/sensors", null, access).statusCode())
                    .isEqualTo(403);
            assertThat(request("POST", "/api/agent/ask", Map.of("question", "TEST-denied"), access).statusCode())
                    .isEqualTo(403);
        }
        verifyNoInteractions(chat);
    }

    @Test
    @Order(4)
    void provisioningRollsBackUserWhenProfileInsertFails() throws Exception {
        String email = "test-rollback-" + UUID.randomUUID() + "@example.invalid";
        jdbc.execute("CREATE FUNCTION " + SCHEMA
                + ".test_reject_profile() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.full_name='TEST-ROLLBACK' THEN RAISE EXCEPTION 'TEST profile insert rejected' USING ERRCODE='23514'; END IF; RETURN NEW; END $$");
        jdbc.execute("CREATE TRIGGER test_reject_profile BEFORE INSERT ON " + SCHEMA
                + ".expert_profile FOR EACH ROW EXECUTE FUNCTION " + SCHEMA + ".test_reject_profile()");
        try (var scope = context
                .withIdentity(new CurrentUserContext.Identity(admin.getEmail(), Role.ADMIN, null, false))) {
            assertThatThrownBy(() -> experts
                    .create(new ExpertDtos.CreateRequest(email, password, "TEST-ROLLBACK", null, "TEST-specialty")))
                    .isInstanceOf(DataIntegrityViolationException.class);
        } finally {
            jdbc.execute("DROP TRIGGER test_reject_profile ON " + SCHEMA + ".expert_profile");
            jdbc.execute("DROP FUNCTION " + SCHEMA + ".test_reject_profile()");
        }
        assertThat(users.findByEmail(email)).isEmpty();
    }

    @Test
    @Order(5)
    void disabledAccountRejectsLoginRefreshAndPreviouslyIssuedProtectedRequests() throws Exception {
        var p = create();
        var user = users.findById(p.path("userId").asLong()).orElseThrow();
        var login = auth.login(new LoginRequest(user.getEmail(), password));
        String old = login.response().accessToken();
        user.setEnabled(false);
        users.saveAndFlush(user);
        assertThat(request("POST", "/api/auth/login", Map.of("email", user.getEmail(), "password", password), null)
                .statusCode()).isEqualTo(401);
        assertThatThrownBy(() -> auth.refresh(login.rawRefreshToken())).isInstanceOf(AuthFailure.class);
        var csrf = request("GET", "/api/auth/csrf", null, null);
        String csrfValue = JSON.readTree(csrf.body()).path("token").asText();
        String csrfCookie = csrf.headers().firstValue("Set-Cookie").orElseThrow().split(";", 2)[0];
        var refresh = http.send(HttpRequest.newBuilder(URI.create("http://localhost:6769/api/auth/refresh"))
                .header("X-XSRF-TOKEN", csrfValue)
                .header("Cookie", csrfCookie + "; refreshToken=" + login.rawRefreshToken())
                .POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(refresh.statusCode()).isEqualTo(401);
        EVIDENCE.add(Map.of("method", "POST", "path", "/api/auth/refresh", "cookie", "[REDACTED]", "csrf", "[REDACTED]",
                "status", refresh.statusCode(), "response", JSON.readTree(refresh.body())));
        for (String path : List.of("/api/expert/profile", "/api/auth/me", "/api/overview")) {
            assertThat(request("GET", path, null, old).statusCode()).isEqualTo(401);
        }
        EVIDENCE.add(Map.of("disabledRefresh", "AuthFailure (401 contract); original refresh token redacted"));
    }

    @Test
    @Order(6)
    void staleRoleAndFarmClaimsCannotRetainAccess() throws Exception {
        String old = adminBearer;
        admin.setRole(Role.EXPERT);
        users.saveAndFlush(admin);
        assertThat(request("GET", "/api/admin/experts", null, old).statusCode()).isEqualTo(401);
        owner.setFarm(otherFarm);
        users.saveAndFlush(owner);
        assertThat(request("GET", "/api/zones", null, ownerBearer).statusCode()).isEqualTo(401);
    }

    @Test
    @Order(7)
    void transitionValidationAuditingAndConcurrentUpdatesAreExplicit() throws Exception {
        var p = create();
        long id = p.path("id").asLong();
        assertThat(request("POST", "/api/admin/experts/" + id + "/verify", Map.of("version", 0, "reason", " "),
                adminBearer).statusCode()).isEqualTo(400);
        assertThat(request("POST", "/api/admin/experts/" + id + "/verify", Map.of("reason", "TEST-no version"),
                adminBearer).statusCode()).isEqualTo(400);
        var start = new CountDownLatch(1);
        Callable<Integer> verify = () -> {
            start.await();
            return request("POST", "/api/admin/experts/" + id + "/verify",
                    Map.of("version", 0, "reason", "TEST-concurrent"), adminBearer).statusCode();
        };
        var pool = Executors.newFixedThreadPool(2);
        try {
            var a = pool.submit(verify);
            var b = pool.submit(verify);
            start.countDown();
            assertThat(List.of(a.get(30, TimeUnit.SECONDS), b.get(30, TimeUnit.SECONDS))).containsExactlyInAnyOrder(200,
                    409);
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.queryForObject("select count(*) from " + SCHEMA + ".expert_status_audit where profile_id=?",
                Long.class, id)).isEqualTo(1L);
        var latest = JSON.readTree(request("GET", "/api/admin/experts/" + id, null, adminBearer).body());
        assertThat(request("POST", "/api/admin/experts/" + id + "/verify",
                Map.of("version", latest.path("version").asLong(), "reason", "TEST-repeat"), adminBearer).statusCode())
                .isEqualTo(409);
        assertThatThrownBy(() -> jdbc
                .update("update " + SCHEMA + ".expert_status_audit set reason='TEST-tamper' where profile_id=?", id))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("delete from " + SCHEMA + ".expert_status_audit where profile_id=?", id))
                .isInstanceOf(DataIntegrityViolationException.class);
        var suspended = transition(latest, "suspend");
        assertThat(request("POST", "/api/admin/experts/" + id + "/suspend",
                Map.of("version", suspended.path("version").asLong(), "reason", "TEST-repeat"), adminBearer)
                .statusCode()).isEqualTo(409);
    }

    @Test
    @Order(8)
    void upgradedDatabaseKeepsAllRoleFarmConstraintsAndProfileOwnership() throws Exception {
        for (Role role : Role.values()) {
            for (boolean assigned : List.of(false, true)) {
                String email = "test-invariant-" + UUID.randomUUID() + "@example.invalid";
                Runnable insert = () -> jdbc.update("insert into " + SCHEMA
                        + ".app_user(email,password_hash,role,farm_id,created_at,enabled) values (?,'TEST-hash',?,?,now(),true)",
                        email, role.name(), assigned ? farm.getId() : null);
                if ((role == Role.OWNER) == assigned) {
                    assertThatCode(insert::run).doesNotThrowAnyException();
                } else {
                    assertThatThrownBy(insert::run).isInstanceOf(DataIntegrityViolationException.class);
                }
            }
        }
        assertThatThrownBy(() -> jdbc.update("insert into " + SCHEMA
                + ".expert_profile(user_id,full_name,specialties,verification_status,created_at,updated_at,version) values (?,'TEST-invalid','TEST','PENDING',now(),now(),0)",
                owner.getId())).isInstanceOf(DataIntegrityViolationException.class);
        var p = create();
        assertThatThrownBy(() -> jdbc.update("update " + SCHEMA + ".app_user set role='ADMIN' where id=?",
                p.path("userId").asLong())).isInstanceOf(DataIntegrityViolationException.class);
        try (var db = TestDatabaseGuard.connection(); var s = db.createStatement()) {
            s.execute(upgrade());
        }
        assertThat(jdbc.queryForObject(
                "select count(*) from " + SCHEMA + ".app_user where email='test-legacy@example.invalid'", Long.class))
                .isEqualTo(1);
        for (String table : List.of("expert_profile", "expert_status_audit")) {
            assertThat(jdbc.queryForObject("select relrowsecurity from pg_class where oid=?::regclass", Boolean.class,
                    SCHEMA + "." + table)).isTrue();
            for (String role : jdbc.queryForList(
                    "select rolname from pg_roles where rolname in ('anon','authenticated')", String.class)) {
                assertThat(jdbc.queryForObject(
                        "select has_table_privilege(?,?,'SELECT') or has_table_privilege(?,?,'INSERT')", Boolean.class,
                        role, SCHEMA + "." + table, role, SCHEMA + "." + table)).isFalse();
            }
        }
        EVIDENCE.add(Map.of("schemaUpgrade",
                "Legacy constraints upgraded; repeated three times; legacy row preserved; invalid scopes rejected"));
    }

    @Test
    @Order(9)
    void upgradePreflightRejectsInvalidExistingRowsWithoutDroppingOldChecks() throws Exception {
        String invalid = SCHEMA + "_invalid";
        try (var db = TestDatabaseGuard.connection(); var s = db.createStatement()) {
            s.execute("CREATE SCHEMA " + invalid);
            try {
                s.execute("CREATE TABLE " + invalid
                        + ".app_user(id bigint primary key, email varchar(254), role varchar(16), farm_id bigint, CONSTRAINT legacy_role CHECK(role in ('ADMIN','OWNER')))");
                s.execute("INSERT INTO " + invalid + ".app_user VALUES(1,'test-invalid@example.invalid','OWNER',null)");
                assertThatThrownBy(() -> s.execute(upgrade().replace(SCHEMA, invalid))).isInstanceOf(SQLException.class)
                        .hasMessageContaining("Invalid existing account role/farm rows");
                s.execute("ROLLBACK");
                try (var result = s.executeQuery("SELECT count(*) FROM pg_constraint WHERE conrelid='" + invalid
                        + ".app_user'::regclass AND conname='legacy_role'")) {
                    result.next();
                    assertThat(result.getInt(1)).isEqualTo(1);
                }
                try (var result = s.executeQuery("SELECT to_regclass('" + invalid + ".expert_profile') IS NULL")) {
                    result.next();
                    assertThat(result.getBoolean(1)).isTrue();
                }
            } finally {
                s.execute("ROLLBACK");
                s.execute("DROP SCHEMA " + invalid + " CASCADE");
            }
        }
        EVIDENCE.add(Map.of("preflight", "Invalid legacy row rejected before DDL; original constraint preserved"));
    }

    @Test
    @Order(9)
    void ownerAndAdminKeepOperationalAccessAndSchedulerRemainsFarmScoped() throws Exception {
        assertThat(request("GET", "/api/zones", null, ownerBearer).statusCode()).isEqualTo(200);
        assertThat(request("GET", "/api/zones/" + zone.getId(), null, ownerBearer).statusCode()).isEqualTo(200);
        assertThat(request("GET", "/api/zones/" + otherZone.getId(), null, ownerBearer).statusCode()).isEqualTo(403);
        assertThat(request("GET", "/api/overview", null, ownerBearer).statusCode()).isEqualTo(200);
        assertThat(request("GET", "/api/farms", null, adminBearer).statusCode()).isEqualTo(200);
        assertThat(request("GET", "/api/overview?farmId=" + otherFarm.getId(), null, adminBearer).statusCode())
                .isEqualTo(200);
        assertReviewDenied(adminBearer);
        try (var scope = context.systemFarm(farm.getId())) {
            context.assertZoneAccess(zone.getCode());
            assertThat(context.getCurrentUser().systemInvocation()).isTrue();
            assertThatThrownBy(() -> context.assertZoneAccess(otherZone.getCode()))
                    .isInstanceOf(ForbiddenException.class);
            assertThat(context.listFarmId()).isEqualTo(farm.getId());
        }
        EVIDENCE.add(Map.of("scheduler",
                "Trusted per-farm authorization integration verified; actual LLM execution not invoked"));
    }

    @Test
    @Order(10)
    void browserEvidenceUsesRealPilotAccountsWhenExplicitlyEnabled() throws Exception {
        Assumptions.assumeTrue("true".equals(System.getenv("EXPERT_BROWSER_VERIFY")),
                "Set EXPERT_BROWSER_VERIFY=true with Vite localhost:5176 for real browser evidence");
        var pending = create();
        var verified = transition(create(), "verify");
        var suspended = transition(transition(create(), "verify"), "suspend");
        var process = new ProcessBuilder("node", Path.of("../../duricare-frontend/scripts/verify-expert-phase1a.mjs")
                .toAbsolutePath().normalize().toString());
        process.directory(Path.of("../../duricare-frontend").toFile());
        process.environment().put("EXPERT_TEST_PASSWORD", password);
        process.environment().put("EXPERT_TEST_PENDING", pending.path("email").asText());
        process.environment().put("EXPERT_TEST_VERIFIED", verified.path("email").asText());
        process.environment().put("EXPERT_TEST_SUSPENDED", suspended.path("email").asText());
        process.redirectErrorStream(true);
        process.redirectOutput(Path.of("target/expert-phase1a-browser.log").toFile());
        var running = process.start();
        assertThat(running.waitFor(180, TimeUnit.SECONDS)).isTrue();
        assertThat(running.exitValue()).as(Files.readString(Path.of("target/expert-phase1a-browser.log"))).isZero();
    }

    @AfterAll
    static void cleanup() throws Exception {
        Files.createDirectories(OUT);
        Files.writeString(OUT.resolve("http-evidence.json"),
                JSON.writerWithDefaultPrettyPrinter().writeValueAsString(EVIDENCE));
        try (var db = TestDatabaseGuard.connection(); var s = db.createStatement()) {
            // Exact random fixture schema created by this class, validated before deletion.
            if (!SCHEMA.matches("test_expert_[a-f0-9]{32}")) {
                throw new IllegalStateException("Unsafe schema");
            }
            s.execute("DROP SCHEMA " + SCHEMA + " CASCADE");
        }
        Files.writeString(OUT.resolve("cleanup.txt"),
                "Dropped only this run's " + SCHEMA + "; shared database unchanged.\n");
    }
}
