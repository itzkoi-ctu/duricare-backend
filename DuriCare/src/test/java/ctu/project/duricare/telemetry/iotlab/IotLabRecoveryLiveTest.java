package ctu.project.duricare.telemetry.iotlab;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.assertj.core.api.SoftAssertions;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.alerting.service.HardAlertRuleEngine;
import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.notification.service.NotificationSender;
import ctu.project.duricare.telemetry.iotlab.client.IotLabClient;
import ctu.project.duricare.telemetry.iotlab.dto.IotLabTimeWindow;
import ctu.project.duricare.testing.IsolatedDatabaseTest;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.assertj.core.api.Assertions.filter;
import static org.assertj.core.api.Assertions.from;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.matches;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Explicit operator opt-in: recovers EXISTING real mappings; keeps all real ingested readings.
 */
@EnabledIfEnvironmentVariable(named = "IOTLAB_RECOVERY_LIVE_TEST", matches = "true")
@IsolatedDatabaseTest
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.jpa.properties.hibernate.default_schema=public",
        "logging.level.org.hibernate.orm.connections.pooling=WARN", "agentic-alert.initial-delay-ms=86400000",
        "refresh-token-cleanup.initial-delay-ms=86400000", "knowledge.ingest-on-startup=false",
        "spring.ai.vectorstore.qdrant.initialize-schema=false", "spring.security.user.password=TEST-unused-password",
        "admin.seed-enabled=false", "iotlab.enabled=true", "iotlab.poll-interval-ms=86400000",
        "iotlab.evaluate-alerts=false"})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class IotLabRecoveryLiveTest {
    @LocalServerPort
    int port;
    @Autowired
    UserRepository accounts;
    @Autowired
    JwtService jwt;
    @Autowired
    IotLabClient source;
    @Autowired
    JdbcTemplate jdbc;
    @MockitoBean(name = "mqttClient")
    MqttClient mqtt;
    @MockitoBean
    NotificationSender notifications;
    @MockitoBean
    AgentChatService llm;
    @MockitoBean
    HardAlertRuleEngine hard;
    final JsonMapper json = JsonMapper.builder().build();
    final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();

    @Test
    void recoversRealStreamsAndReconcilesPlatformCountsThroughAuthenticatedHttp() throws Exception {
        var admin = accounts.findByEmail(required("ADMIN_SEED_EMAIL"))
                .filter(u -> u.isEnabled() && u.getRole() == Role.ADMIN).orElseThrow();
        String token = jwt.generateAccessToken(admin);
        var evidence = new LinkedHashMap<String, Object>();
        evidence.put("executedAt", Instant.now().toString());
        evidence.put("environment",
                "Real public database + real IoT Lab; local Boot HTTP server; unrelated MQTT/alert/LLM integrations mocked");
        evidence.put("authentication",
                "JWT signed by configured backend JwtService for existing enabled ADMIN; login flow is not tested");
        var before = request("GET", "/api/admin/iotlab/status", null, token, 200);
        evidence.put("before", before);
        var targets = new LinkedHashMap<Long, JsonNode>();
        for (var m : before.path("mappings")) {
            if (Set.of(104L, 105L, 95L).contains(m.path("streamId").asLong())) {
                targets.put(m.path("streamId").asLong(), m);
            }
        }
        assertThat(targets.keySet()).containsExactlyInAnyOrder(104L, 105L, 95L);
        for (var m : targets.values()) {
            assertThat(m.path("enabled").asBoolean()).isTrue();
        }
        assertThat(before.path("running").asBoolean()).isFalse();
        Long oldMax = jdbc.queryForObject("select coalesce(max(id),0) from public.sensor_reading", Long.class);
        Long oldCount = jdbc.queryForObject("select count(*) from public.sensor_reading where id<=?", Long.class,
                oldMax);
        var denied = new LinkedHashMap<String, Integer>();
        String anyReset = "/api/admin/iotlab/mappings/" + targets.values().iterator().next().path("id").asLong()
                + "/reset-progress";
        request("POST", anyReset, "{}", null, 401);
        denied.put("anonymous", 401);
        var owner = new User();
        owner.setEmail("TEST-IOTLAB-denied@example.invalid");
        owner.setRole(Role.OWNER);
        owner.setFarm(Farm.builder().id(1L).build());
        request("POST", anyReset, "{}", jwt.generateAccessToken(owner), 403);
        denied.put("OWNER", 403);
        evidence.put("resetAuthorization", denied);
        Instant from = IotLabTimeWindow.floor(Instant.now().minus(Duration.ofHours(24)));
        var resets = new LinkedHashMap<String, Object>();
        for (var entry : targets.entrySet()) {
            String path = "/api/admin/iotlab/mappings/" + entry.getValue().path("id").asLong() + "/reset-progress";
            var response = request("POST", path, json.writeValueAsString(Map.of("from", from.toString())), token, 200);
            resets.put(entry.getKey().toString(),
                    Map.of("method", "POST", "path", path, "from", from.toString(), "response", response));
        }
        evidence.put("resets", resets);
        save(evidence);
        var first = request("POST", "/api/admin/iotlab/sync?days=1", null, token, 200);
        evidence.put("firstSync", first);
        var status = request("GET", "/api/admin/iotlab/status", null, token, 200);
        evidence.put("firstStatus", status);
        Instant to = IotLabTimeWindow.ceil(Instant.parse(first.path("startedAt").asString()));
        var comparisons = new LinkedHashMap<String, Object>();
        var soft = new SoftAssertions();
        for (var entry : targets.entrySet()) {
            long stream = entry.getKey();
            var mapping = entry.getValue();
            var page = source.fetchObservations(List.of(stream), from, to, 1, 0);
            long fetched = first.path("statistics").path("perStream").path(Long.toString(stream)).path("fetched")
                    .asLong();
            Long dbCount = jdbc.queryForObject(
                    "select count(*) from public.sensor_reading r join public.sensor s on s.id=r.sensor_id where r.source='IOTLAB' and s.zone_id=? and s.type=? and r.record_at>=? and r.record_at<=?",
                    Long.class, mapping.path("zoneId").asLong(), mapping.path("sensorType").asString(),
                    Timestamp.from(from), Timestamp.from(to));
            comparisons.put(Long.toString(stream),
                    Map.of("startTime", IotLabTimeWindow.format(from), "endTime", IotLabTimeWindow.format(to), "top", 1,
                            "platformCount", page.count(), "perStreamFetched", fetched, "databaseRowsInWindow",
                            dbCount));
            soft.assertThat(fetched).as("stream %s fetched equals direct byRange top=1 count", stream)
                    .isEqualTo(page.count());
            soft.assertThat(dbCount).as("stream %s database rows match platform", stream).isEqualTo(page.count());
        }
        evidence.put("comparisons", comparisons);
        save(evidence);
        var second = request("POST", "/api/admin/iotlab/sync?days=1", null, token, 200);
        evidence.put("secondSync", second);
        var after = request("GET", "/api/admin/iotlab/status", null, token, 200);
        evidence.put("after", after);
        soft.assertThat(second.path("statistics").path("inserted").asLong()).as("second run inserted").isZero();
        soft.assertThat(first.path("outcome").asString()).isEqualTo("COMPLETED");
        soft.assertThat(second.path("outcome").asString()).isEqualTo("COMPLETED");
        for (var mapping : after.path("mappings")) {
            if (!targets.containsKey(mapping.path("streamId").asLong())) {
                continue;
            }
            soft.assertThat(mapping.path("pendingFrom").isNull()).isTrue();
            soft.assertThat(mapping.path("pendingTo").isNull()).isTrue();
            soft.assertThat(mapping.path("pendingEnd").isNull()).isTrue();
            soft.assertThat(mapping.path("lastError").isNull()).isTrue();
            soft.assertThat(mapping.path("blockedSince").isNull()).isTrue();
            soft.assertThat(mapping.path("lastResultTime").isString()).isTrue();
            if (mapping.path("lastResultTime").isString()) {
                soft.assertThat(Instant.parse(mapping.path("lastResultTime").asString()))
                        .as("stream %s fresh within 20 minutes", mapping.path("streamId").asLong())
                        .isAfter(Instant.now().minus(Duration.ofMinutes(20)));
            }
        }
        Long preserved = jdbc.queryForObject("select count(*) from public.sensor_reading where id<=?", Long.class,
                oldMax);
        evidence.put("readingsPreserved", Map.of("oldMaxId", oldMax, "before", oldCount, "after", preserved));
        soft.assertThat(preserved).isEqualTo(oldCount);
        evidence.put("progressTableSecurity", jdbc.queryForList(
                "select c.relrowsecurity,has_table_privilege('anon',c.oid,'SELECT') as anon_select,has_table_privilege('authenticated',c.oid,'SELECT') as authenticated_select from pg_class c join pg_namespace n on n.oid=c.relnamespace where n.nspname='public' and c.relname='iotlab_mapping_progress'"));
        evidence.put("assertionFailures", soft.errorsCollected().stream().map(Throwable::getMessage).toList());
        save(evidence);
        verifyNoInteractions(hard, notifications, llm);
        soft.assertAll();
    }

    private JsonNode request(String method, String path, String body, String token, int expected) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofMinutes(10));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            request.header("Content-Type", "application/json");
        }
        var response = http.send(request
                .method(method,
                        body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as("%s %s HTTP status", method, path).isEqualTo(expected);
        return response.body().isBlank() ? json.createObjectNode() : json.readTree(response.body());
    }

    private void save(Map<String, Object> evidence) throws Exception {
        Path directory = Path.of("verification", "iotlab-phase1a2");
        Files.createDirectories(directory);
        Files.writeString(directory.resolve("live-recovery.json"),
                json.writerWithDefaultPrettyPrinter().writeValueAsString(evidence));
    }

    private static String required(String key) {
        String value = System.getenv(key);
        assertThat(value).as("Required environment variable %s", key).isNotBlank();
        return value;
    }
}
