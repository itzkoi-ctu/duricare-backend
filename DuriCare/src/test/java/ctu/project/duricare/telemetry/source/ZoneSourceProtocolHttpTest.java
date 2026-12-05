package ctu.project.duricare.telemetry.source;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.MapPropertySource;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import ctu.project.duricare.farm.layout.config.FarmVisualSettings;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.exception.AuthorizationExceptionHandler;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.identity.security.SecurityConfig;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.config.ZoneSourceSettings;
import ctu.project.duricare.telemetry.source.controller.ZoneSourceAdminController;
import ctu.project.duricare.telemetry.source.controller.ZoneSourceHttpAdvice;
import ctu.project.duricare.telemetry.source.controller.ZoneSourceStatusController;
import ctu.project.duricare.telemetry.source.dto.SourceDtos;
import ctu.project.duricare.telemetry.source.service.SourceRegistryService;
import ctu.project.duricare.telemetry.source.service.ZoneSourceCodec;
import ctu.project.duricare.telemetry.source.service.ZoneSourceCodecTestAccess;
import ctu.project.duricare.telemetry.source.service.ZoneSourceReader;
import ctu.project.duricare.telemetry.source.service.ZoneSourceService;
import ctu.project.duricare.telemetry.source.service.ZoneSourceServiceTestAccess;
import ctu.project.duricare.testing.IsolatedDatabaseTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.from;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.calls;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

/** Actual security/JWT/filter/controllers/services and disposable PostgreSQL; no provider beans. */
@IsolatedDatabaseTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ZoneSourceProtocolHttpTest {
    ZoneSourceProtocolSupport s;
    ZoneSourceProtocolSupport.Fixture f;
    AnnotationConfigWebApplicationContext context;
    MockMvc mvc;
    JwtService jwt;
    @Configuration
    @EnableWebSecurity
    @EnableWebMvc
    @Import({SecurityConfig.class, JwtService.class, ZoneSourceAdminController.class, ZoneSourceStatusController.class,
            ZoneSourceHttpAdvice.class, AuthorizationExceptionHandler.class})
    static class Web {
    }
    @BeforeAll
    void start() throws Exception {
        s = new ZoneSourceProtocolSupport();
        s.start();
        f = s.f;
        web(f.service, f.reader);
    }
    @AfterAll
    void stop() {
        if (context != null) {
            context.close();
        }
        if (s != null) {
            s.close();
        }
    }
    void web(ZoneSourceService service, ZoneSourceReader reader) {
        if (context != null) {
            context.close();
        }
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.getEnvironment().getPropertySources()
                .addFirst(new MapPropertySource("test", Map.of("jwt.secret", "A".repeat(43) + "=",
                        "cors.allowed-origins", "http://localhost:5199", "auth.csrf-cookie-secure", "false")));
        context.addBeanFactoryPostProcessor(b -> {
            b.registerSingleton("sourceService", service);
            b.registerSingleton("sourceReader", reader);
            b.registerSingleton("users", new JpaRepositoryFactory(f.em).getRepository(UserRepository.class));
        });
        context.register(Web.class);
        context.refresh();
        jwt = context.getBean(JwtService.class);
        mvc = webAppContextSetup(context).apply(springSecurity()).build();
    }
    @BeforeEach
    void reset() {
        s.trace.reset();
        web(f.service, f.reader);
    }
    @AfterEach
    void evidence(TestInfo info) throws Exception {
        s.save(info.getDisplayName());
        s.trace.reset();
    }
    String admin() {
        return jwt.generateAccessToken(
                new JpaRepositoryFactory(f.em).getRepository(UserRepository.class).findById(f.adminId).orElseThrow());
    }
    String token(User user) {
        return jwt.generateAccessToken(user);
    }
    MvcResult post(String body, String token, int status) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post("/api/v2/admin/source-operations")
                .header("Authorization", "Bearer " + token).contentType("application/json")
                .content(body.getBytes(StandardCharsets.UTF_8))).andExpect(status().is(status)).andReturn();
    }
    MvcResult post(Map<String, Object> body, String token, int status) throws Exception {
        return post(ZoneSourceCodecTestAccess.JSON.writeValueAsString(body), token, status);
    }
    String statusPath(ZoneSourceIntegrationTest.Target t) {
        return "/api/v2/zones/" + t.code() + "/source-status";
    }
    String history(ZoneSourceIntegrationTest.Target t, long sensor) {
        return "/api/v2/zones/" + t.code() + "/source-assignments?sensorId=" + sensor;
    }
    @Test
    void ownerOwnHistoryForeignSensorAndPermissionOrdering() throws Exception {
        var t = f.target();
        var foreign = f.target();
        try (var a = f.admin()) {
            f.service.command(f.command(f.assign(t, t.stream())));
        }
        var owner = s.account(Role.OWNER, t.farm());
        String own = token(owner);
        String before = s.state();
        mvc.perform(get(statusPath(t)).header("Authorization", "Bearer " + own)).andExpect(status().isOk())
                .andExpect(jsonPath("$.farmId").value("" + t.farm()));
        var body = mvc.perform(get(history(t, t.sensor())).header("Authorization", "Bearer " + own))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("createdBy", "reason", "mqttTopic", "expectedExternalSensorId",
                "latestAssignmentVersion", "configRef", "closeAudit");
        mvc.perform(get(history(t, foreign.sensor())).header("Authorization", "Bearer " + own))
                .andExpect(status().isForbidden());
        mvc.perform(get(statusPath(foreign) + "?limit=BAD").header("Authorization", "Bearer " + own))
                .andExpect(status().isForbidden());
        var off = s.service(false, f.catalog);
        web(off, s.reader(off, Clock.systemUTC()));
        mvc.perform(get(statusPath(foreign)).header("Authorization", "Bearer " + own))
                .andExpect(status().isForbidden());
        mvc.perform(get(history(t, foreign.sensor())).header("Authorization", "Bearer " + own))
                .andExpect(status().isForbidden());
        mvc.perform(get(statusPath(t)).header("Authorization", "Bearer " + own))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.error").value("ZS_DISABLED"));
        mvc.perform(get("/api/v2/admin/source-nodes?providerId=1&limit=BAD").header("Authorization", "Bearer " + own))
                .andExpect(status().isForbidden());
        assertThat(s.state()).isEqualTo(before);
    }
    @Test
    void unavailableStorageReturns503NeverEmptyEvidence() throws Exception {
        var t = f.target();
        try (var a = f.admin()) {
            f.service.command(f.command(f.assign(t, t.stream())));
        }
        String before = s.state();
        String owner = token(s.account(Role.OWNER, t.farm()));
        f.root.execute("CREATE FUNCTION " + f.app
                + ".test_read_fail() RETURNS boolean LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'TEST_READ_FAILURE'; END $$");
        f.root.execute("GRANT EXECUTE ON FUNCTION " + f.app + ".test_read_fail() TO " + f.role);
        f.root.execute(
                "CREATE POLICY test_read_failure ON " + f.app + ".source_assignment AS RESTRICTIVE FOR SELECT TO "
                        + f.role + " USING (" + f.app + ".test_read_fail())");
        try {
            for (String path : List.of(statusPath(t), history(t, t.sensor()))) {
                var response = mvc.perform(get(path).header("Authorization", "Bearer " + owner))
                        .andExpect(status().isServiceUnavailable())
                        .andExpect(jsonPath("$.error").value("ZS_STORE_UNAVAILABLE")).andReturn();
                assertThat(response.getResponse().getContentAsString()).doesNotContain("NEVER_RECORDED", "items",
                        "TEST_READ_FAILURE", "select ");
            }
        } finally {
            f.root.execute("DROP POLICY test_read_failure ON " + f.app + ".source_assignment");
            f.root.execute("DROP FUNCTION " + f.app + ".test_read_fail()");
        }
        // account creation is outside the business snapshot; registry/receipt/reading state is unchanged.
        assertThat(s.state()).isEqualTo(before);
    }
    @ParameterizedTest
    @ValueSource(strings = {"wrong-type", "wrong-unit", "wrong-topic", "external-id", "mqtt-reactivation",
            "mapping-on-mqtt", "target-zone"})
    void transportAndTargetNegativesNeverWrite(String variant) throws Exception {
        var t = f.target();
        var body = f.assign(t, t.stream());
        switch (variant) {
            case "wrong-type" ->
                f.root.update("UPDATE " + f.app + ".sensor SET type='HUMIDITY' WHERE id=?", t.sensor());
            case "wrong-unit" -> body.put("expectedUnit", "F");
            case "wrong-topic" -> body.put("mqttTopic", "durian/OTHER/sensors");
            case "external-id" -> body.put("expectedExternalSensorId", "101");
            case "mqtt-reactivation" -> body.put("reactivatePolling", true);
            case "mapping-on-mqtt" -> body.put("mappingId", "1");
            case "target-zone" -> body.put("sensorId", "" + f.target().sensor());
        }
        String before = s.state();
        post(body, admin(), variant.equals("mapping-on-mqtt") ? 400 : 409);
        assertThat(s.state()).isEqualTo(before);
    }
    @ParameterizedTest
    @ValueSource(strings = {"nul", "high-surrogate", "low-surrogate", "reason-control", "id-overflow", "numeric-id",
            "unknown", "duplicate", "reason-too-long", "body-too-long"})
    void invalidInputHasZeroBusinessEffects(String variant) throws Exception {
        var t = f.target();
        var data = s.node(t);
        String body = ZoneSourceCodecTestAccess.JSON.writeValueAsString(data);
        body = switch (variant) {
            case "nul" -> body.replace("TEST-protocol\"", "TEST\\u0000protocol\"");
            case "high-surrogate" -> body.replace("TEST-protocol\"", "TEST\\ud800protocol\"");
            case "low-surrogate" -> body.replace("TEST-protocol\"", "TEST\\udc00protocol\"");
            case "reason-control" -> body.replace("TEST-protocol\"", "TEST\\nprotocol\"");
            case "id-overflow" ->
                body.replace("\"providerId\":\"" + t.provider() + "\"", "\"providerId\":\"9223372036854775808\"");
            case "numeric-id" ->
                body.replace("\"providerId\":\"" + t.provider() + "\"", "\"providerId\":" + t.provider());
            case "unknown" -> body.substring(0, body.length() - 1) + ",\"unknown\":true}";
            case "duplicate" -> body.substring(0, body.length() - 1) + ",\"reason\":\"duplicate\"}";
            case "reason-too-long" ->
                body.replace("\"reason\":\"TEST-protocol\"", "\"reason\":\"" + "R".repeat(1001) + "\"");
            case "body-too-long" -> body + " ".repeat(16385);
            default -> throw new IllegalArgumentException();
        };
        String before = s.state();
        post(body, admin(), 400);
        assertThat(s.state()).isEqualTo(before);
    }
    @Test
    void exactBodyBoundaryUnicodeCanonicalIdentityAndHistoricalRecovery() throws Exception {
        var t = f.target();
        var data = s.node(t);
        data.put("displayName", "Cây 🌳 é");
        data.put("reason", "R".repeat(1000));
        String body = ZoneSourceCodecTestAccess.JSON.writeValueAsString(data);
        body += " ".repeat(16384 - body.getBytes(StandardCharsets.UTF_8).length);
        String auth = admin();
        var first = post(body, auth, 201);
        var firstJson = ZoneSourceCodecTestAccess.JSON.readTree(first.getResponse().getContentAsString());
        var reverse = new LinkedHashMap<String, Object>();
        new ArrayList<>(data.keySet()).stream().sorted(Comparator.reverseOrder())
                .forEach(k -> reverse.put(k, data.get(k)));
        reverse.put("contractVersion", "ZS-1");
        var retry = post(" \n" + ZoneSourceCodecTestAccess.JSON.writeValueAsString(reverse) + "\n", auth, 200);
        var replay = ZoneSourceCodecTestAccess.JSON.readTree(retry.getResponse().getContentAsString());
        assertThat(replay.get("replayed").booleanValue()).isTrue();
        assertThat(replay.get("after")).isEqualTo(firstJson.get("after"));
        assertThat(replay.get("appliedAt")).isEqualTo(firstJson.get("appliedAt"));
        String before = s.state();
        for (String key : List.of("reason", "kind", "providerId")) {
            var changed = new LinkedHashMap<>(data);
            if (key.equals("reason")) {
                changed.put(key, "changed");
            } else if (key.equals("providerId")) {
                changed.put(key, "9223372036854775807");
            } else {
                changed.remove("nodeKind");
                changed.remove("displayName");
                changed.put("kind", "REGISTER_STREAM");
                changed.put("mqttTopic", "durian/" + t.code() + "/sensors");
                changed.put("sensorType", "TEMPERATURE");
            }
            assertThat(ZoneSourceCodecTestAccess.JSON
                    .readTree(post(changed, auth, 409).getResponse().getContentAsString()).get("error").asString())
                    .isEqualTo("ZS_OPERATION_BODY_CONFLICT");
        }
        assertThat(s.state()).isEqualTo(before);
    }
    @Test
    void historicReceiptSurvivesCloseReopenAndActorPrivilegeChanges() throws Exception {
        var t = f.target();
        var body = f.assign(t, t.stream());
        var c = f.command(body);
        String auth = admin();
        var first = post(body, auth, 201);
        long id = f.assignment(t.stream());
        post(s.disable(t, t.stream(), id, 1), auth, 201);
        var reopen = f.assign(t, t.stream());
        reopen.put("newExpectedVersion", "1");
        reopen.put("expectedCurrentAssignmentId", "" + id);
        reopen.put("expectedCurrentState", "CLOSED");
        post(reopen, auth, 201);
        var historic = mvc.perform(
                get("/api/v2/admin/source-operations/" + c.operationId()).header("Authorization", "Bearer " + auth))
                .andExpect(status().isOk()).andReturn();
        assertThat(ZoneSourceCodecTestAccess.JSON.readTree(historic.getResponse().getContentAsString()))
                .isEqualTo(ZoneSourceCodecTestAccess.JSON.readTree(first.getResponse().getContentAsString()));
        post(body, auth, 200);
        assertThat(f.db.jdbc().queryForObject(
                "SELECT version FROM " + f.app + ".source_assignment WHERE source_stream_id=? AND effective_to IS NULL",
                Long.class, t.stream())).isEqualTo(2);
        var other = s.account(Role.ADMIN, null);
        String otherToken = token(other);
        mvc.perform(get("/api/v2/admin/source-operations/" + c.operationId()).header("Authorization",
                "Bearer " + otherToken)).andExpect(status().isNotFound());
        f.root.update("UPDATE " + f.app + ".app_user SET enabled=false WHERE id=?", f.adminId);
        try {
            mvc.perform(
                    get("/api/v2/admin/source-operations/" + c.operationId()).header("Authorization", "Bearer " + auth))
                    .andExpect(status().isUnauthorized());
            try (var a = f.admin()) {
                assertThatThrownBy(() -> f.service.operation(c.operationId())).isInstanceOf(ForbiddenException.class);
                assertThatThrownBy(() -> f.service.command(c)).isInstanceOf(ForbiddenException.class);
            }
        } finally {
            f.root.update("UPDATE " + f.app + ".app_user SET enabled=true WHERE id=?", f.adminId);
        }
    }
    @Test
    void committedHttpResponseDroppedAtLoopbackBridgeRecoversSameOperation() throws Exception {
        var t = f.target();
        var data = s.node(t);
        String auth = admin();
        String body = ZoneSourceCodecTestAccess.JSON.writeValueAsString(data);
        var command = f.command(data);
        long nodes = f.root.queryForObject("SELECT count(*) FROM " + f.app + ".source_node", Long.class);
        var calls = new AtomicInteger();
        var failure = new AtomicReference<Throwable>();
        var applied = new CountDownLatch(1);
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/drop", exchange -> {
            try {
                calls.incrementAndGet();
                byte[] input = exchange.getRequestBody().readAllBytes();
                mvc.perform(MockMvcRequestBuilders.post("/api/v2/admin/source-operations")
                        .header("Authorization", exchange.getRequestHeaders().getFirst("Authorization"))
                        .contentType("application/json").content(input)).andExpect(status().isCreated());
                applied.countDown();
            } catch (Throwable error) {
                failure.set(error);
                applied.countDown();
            } finally {
                exchange.close();
            }
        });
        server.start();
        try (var socket = new Socket("127.0.0.1", server.getAddress().getPort())) {
            socket.setSoTimeout(5000);
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            String head = "POST /drop HTTP/1.1\r\nHost: localhost\r\nAuthorization: Bearer " + auth
                    + "\r\nContent-Type: application/json\r\nContent-Length: " + bytes.length
                    + "\r\nConnection: close\r\n\r\n";
            socket.getOutputStream().write(head.getBytes(StandardCharsets.US_ASCII));
            socket.getOutputStream().write(bytes);
            socket.getOutputStream().flush();
            assertThat(socket.getInputStream().readAllBytes()).isEmpty();
            assertThat(applied.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(failure.get()).isNull();
        } finally {
            server.stop(0);
        }
        assertThat(calls.get()).isEqualTo(1);
        mvc.perform(get("/api/v2/admin/source-operations/" + command.operationId()).header("Authorization",
                "Bearer " + auth)).andExpect(status().isOk())
                .andExpect(jsonPath("$.resultSemantics").value("HISTORICAL_APPLIED"));
        post(data, auth, 200);
        assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app + ".source_node", Long.class))
                .isEqualTo(nodes + 1);
    }
    @Test
    void oversizedReceiptFaultRollsBackRealRegistryInsert() throws Exception {
        var t = f.target();
        var registry = mock(SourceRegistryService.class);
        when(registry.createNode(any())).thenAnswer(i -> {
            var actual = f.registry.createNode(i.getArgument(0));
            return new SourceDtos.NodeResponse(actual.id(), actual.providerId(), actual.kind(), actual.externalId(),
                    "X".repeat(33000));
        });
        var injected = new ZoneSourceService(new ZoneSourceSettings(true), f.db, f.catalog, f.users,
                new SourceIdentityProperties(true, false), new FarmVisualSettings(true), registry, f.routing, f.binding,
                f.coordinator);
        web(injected, s.reader(injected, Clock.systemUTC()));
        String before = s.state();
        post(s.node(t), admin(), 400);
        assertThat(s.state()).isEqualTo(before);
    }
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void iotlabCurrentAndClosedOtherSensorRequireExplicitHandoffReview(boolean closed) throws Exception {
        var old = f.target();
        var next = f.target();
        var i = s.iot(old, true);
        if (closed) {
            try (var a = f.admin()) {
                f.service.command(f.command(s.disable(old, i.stream(), i.assignment(), 1)));
            }
        }
        long version = f.root.queryForObject("SELECT version FROM " + f.app + ".iotlab_stream_mapping WHERE id=?",
                Long.class, i.mapping());
        var request = f.assign(next, i.stream());
        request.putAll(ZoneSourceServiceTestAccess.map("newExpectedVersion", "1", "expectedCurrentAssignmentId",
                "" + i.assignment(), "expectedCurrentState", closed ? "CLOSED" : "OPEN", "mqttTopic", null, "mappingId",
                "" + i.mapping(), "expectedMappingVersion", "" + version, "bindIfUnbound", false));
        String before = s.state();
        var response = post(request, admin(), 409);
        assertThat(ZoneSourceCodecTestAccess.JSON.readTree(response.getResponse().getContentAsString()).get("error")
                .asString()).isEqualTo("ZS_HANDOFF_REVIEW_REQUIRED");
        assertThat(s.state()).isEqualTo(before);
    }
    @ParameterizedTest
    @ValueSource(longs = {7199, 7200, 7201, -1})
    void exactAgeWithFixedClockRealPersistedEvidence(long age) throws Exception {
        var t = f.target();
        try (var a = f.admin()) {
            f.service.command(f.command(f.assign(t, t.stream())));
        }
        var now = Instant.now().plusSeconds(2).truncatedTo(ChronoUnit.MICROS);
        long assignment = f.assignment(t.stream());
        f.root.update("INSERT INTO " + f.app
                + ".sensor_reading(sensor_id,value,record_at,source,identity_version,source_stream_id,source_assignment_id,received_at,accepted_at,receipt_id,time_basis,identity_assurance) VALUES(?,27,?,'MQTT',1,?,?,?,?,?,'SERVER_RECEIVED_TIME','ROUTING_ONLY')",
                t.sensor(), Timestamp.from(now.minusSeconds(20000)), t.stream(), assignment,
                Timestamp.from(now.minusSeconds(age)), Timestamp.from(now), UUID.randomUUID());
        web(f.service, s.reader(f.service, Clock.fixed(now, ZoneOffset.UTC)));
        var owner = s.account(Role.OWNER, t.farm());
        String expected = age < 0 ? "TIME_INCONSISTENT" : age <= 7200 ? "RECORDED_RECENTLY" : "RECORDED_OLD";
        mvc.perform(get(statusPath(t)).header("Authorization", "Bearer " + token(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].recordingEvidence[0].state").value(expected));
    }
}
