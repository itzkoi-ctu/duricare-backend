package ctu.project.duricare.telemetry.iotlab;

import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import jakarta.persistence.EntityManagerFactory;

import io.qdrant.client.QdrantClient;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.annotation.DirtiesContext.ClassMode;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.alerting.config.AlertProperties;
import ctu.project.duricare.alerting.entity.AlertSource;
import ctu.project.duricare.alerting.repository.AlertRepository;
import ctu.project.duricare.alerting.service.HardAlertRuleEngine;
import ctu.project.duricare.assistant.conversation.repository.ConversationDatabasePrivacy;
import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.assistant.tool.MoistureTrendTool;
import ctu.project.duricare.assistant.tool.SensorDataTool;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.entity.Tree;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.farm.repository.FarmRepository;
import ctu.project.duricare.farm.repository.TreeRepository;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.notification.service.NotificationSender;
import ctu.project.duricare.overview.service.OverviewService;
import ctu.project.duricare.telemetry.analytics.dto.MoistureTrendResult;
import ctu.project.duricare.telemetry.analytics.service.IMoistureTrendService;
import ctu.project.duricare.telemetry.analytics.service.MoistureBacktest.Request;
import ctu.project.duricare.telemetry.dto.MetricStatus;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.iotlab.client.IotLabClient;
import ctu.project.duricare.telemetry.iotlab.client.ObservationResultParser;
import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;
import ctu.project.duricare.telemetry.iotlab.dto.IotLabRunTrigger;
import ctu.project.duricare.telemetry.iotlab.dto.IotLabTimeWindow;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabMappingProgress;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabStreamMapping;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabHealthNotificationRepository;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabMappingProgressRepository;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabRunLogRepository;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabStreamMappingRepository;
import ctu.project.duricare.telemetry.iotlab.service.IIotLabAlertService;
import ctu.project.duricare.telemetry.iotlab.service.IIotLabRunLogService;
import ctu.project.duricare.telemetry.iotlab.service.IotLabExecutionGate;
import ctu.project.duricare.telemetry.iotlab.service.IotLabHealthService;
import ctu.project.duricare.telemetry.iotlab.service.IotLabIngestService;
import ctu.project.duricare.telemetry.iotlab.service.IotLabRunLogService;
import ctu.project.duricare.telemetry.iotlab.worker.IotLabPoller;
import ctu.project.duricare.telemetry.policy.ThresholdPolicy;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;
import ctu.project.duricare.telemetry.repository.SensorRepository;
import ctu.project.duricare.telemetry.repository.ZoneSoilMoistureTrendProjection;
import ctu.project.duricare.telemetry.service.SensorReadingQueryService;
import ctu.project.duricare.telemetry.service.SoilProfileService;
import ctu.project.duricare.testing.HistoricalJpaFixture;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;
import ctu.project.duricare.weather.service.WeatherService;

import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.NOW;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.Server;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.client;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.mapping;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.properties;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.respond;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.row;
import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.filter;
import static org.assertj.core.api.Assertions.from;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.anyList;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.argThat;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.isNotNull;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.matches;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Real Boot HTTP/JPA in an ephemeral schema. Never inserts fixtures in public tables.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "agentic-alert.initial-delay-ms=86400000", "refresh-token-cleanup.initial-delay-ms=86400000",
        "knowledge.ingest-on-startup=false", "spring.ai.vectorstore.qdrant.initialize-schema=false",
        "spring.security.user.password=TEST-unused-password", "admin.seed-enabled=false",
        "jwt.allow-ephemeral-key=true", "spring.profiles.active=local", "iotlab.enabled=true",
        "iotlab.poll-interval-ms=86400000", "iotlab.evaluate-alerts=true", "spring.jpa.hibernate.ddl-auto=validate"})
@IsolatedDatabaseTest
@DirtiesContext(classMode = ClassMode.AFTER_CLASS)
class IotLabDatabaseIntegrationTest {
    // Explicit historical schema fixture only, guarded by IsolatedDatabaseTest.
    @Test
    void extendedMappingCreatesSensorsOnceAndExportsChemistryWithRealScopedQueriesAndUpgradedChecks() throws Exception {
        progress.deleteAll();
        mappings.deleteAll();
        var admin = accounts.findByEmail("test-admin@example.invalid").orElseGet(() -> {
            var u = new User();
            u.setEmail("test-admin@example.invalid");
            u.setRole(Role.ADMIN);
            u.setPasswordHash("TEST-not-a-login-hash");
            return accounts.saveAndFlush(u);
        });
        for (var type : SensorType.values()) {
            if (!type.isMappingCreated()) {
                continue;
            }
            long stream = 9000L + type.ordinal();
            String unit = type == SensorType.SOIL_PH
                    ? "NONE"
                    : type == SensorType.SOIL_EC ? "µS/cm" : type == SensorType.BATTERY_VOLTAGE ? "V" : "mg/kg";
            var body = Map.of("streamId", stream, "stationId", 23, "zoneId", zone.getId(), "sensorType", type,
                    "expectedSensorId", stream, "expectedUnit", unit, "enabled", true);
            var created = request("PUT", "/api/admin/iotlab/mappings", JSON.writeValueAsString(body), Role.ADMIN);
            assertThat(created.statusCode()).as(created.body()).isEqualTo(200);
            var update = new HashMap<String, Object>(body);
            update.put("id", JSON.readTree(created.body()).path("id").asLong());
            assertThat(request("PUT", "/api/admin/iotlab/mappings", JSON.writeValueAsString(update), Role.ADMIN)
                    .statusCode()).isEqualTo(200);
            assertThat(jdbc.queryForObject("select count(*) from " + SCHEMA + ".sensor where zone_id=? and type=?",
                    Long.class, zone.getId(), type.name())).isEqualTo(1);
            var newSensor = sensors.findByZoneCodeAndType(zone.getCode(), type).orElseThrow();
            assertThat(newSensor.getUnit()).isEqualTo(unit);
            var row = new SensorReading();
            row.setSensor(newSensor);
            row.setValue(type == SensorType.SOIL_PH ? 9.0 : 122.5);
            row.setRecordAt(Instant.now().minusSeconds(5));
            row.setSource("IOTLAB");
            row.setExternalId("TEST-S1-" + UUID.randomUUID());
            readings.saveAndFlush(row);
            var exported = request("GET", "/api/zones/" + zone.getCode() + "/sensors/" + type + "/readings", null,
                    Role.ADMIN);
            assertThat(exported.statusCode()).isEqualTo(200);
            assertThat(exported.body()).contains("IOTLAB");
        }
        try (var scope = users
                .withIdentity(new CurrentUserContext.Identity(admin.getEmail(), Role.ADMIN, null, false))) {
            var response = overview.getOverview(farmId, null).zones().get(0);
            assertThat(response.soilProfile().ph().value()).isEqualTo(9);
            assertThat(response.soilProfile().ph().status()).isEqualTo(MetricStatus.NO_TARGET);
        }
        assertThat(readings.findLatestForZoneTypes(zone.getCode(), SoilProfileService.TYPES)).hasSize(5);
        assertThat(readings.findHistoryForZoneTypes(zone.getCode(), SoilProfileService.TYPES,
                Instant.now().minusSeconds(3600), Instant.now())).hasSize(5);
        var sqlText = new String(getClass().getResourceAsStream("/db/soil-sensor-types.sql").readAllBytes(),
                StandardCharsets.UTF_8);
        jdbc.execute(sqlText.replace("__SCHEMA__", SCHEMA));
        assertThat(sensors.findByZoneCodeAndType(zone.getCode(), SensorType.TEMPERATURE)).isPresent();
    }

    static final String SCHEMA = "test_iotlab_" + UUID.randomUUID().toString().replace("-", "");
    static Server remote;
    static volatile List<IotLabClient.Observation> remoteRows = List.of();
    static final JsonMapper JSON = JsonMapper.builder().build();

    @DynamicPropertySource
    static void isolated(DynamicPropertyRegistry registry) throws Exception {
        if (!SCHEMA.matches("test_iotlab_[a-f0-9]{32}")) {
            throw new IllegalStateException("Unsafe schema name");
        }
        try (var db = connection()) {
            db.createStatement().execute("CREATE SCHEMA " + SCHEMA);
            // Explicit historical fixture expansion adds fields before application validation.
            db.createStatement().execute("CREATE TABLE " + SCHEMA
                    + ".sensor_reading (id bigint generated by default as identity primary key, record_at timestamptz not null, value double precision not null, sensor_id bigint not null)");
            db.createStatement().execute("CREATE TABLE " + SCHEMA
                    + ".zone (id bigint generated by default as identity primary key, code varchar(255) not null unique)");
            db.createStatement().execute("CREATE TABLE " + SCHEMA
                    + ".sensor (id bigint generated by default as identity primary key, type varchar(255), unit varchar(255), zone_id bigint)");
            db.createStatement().execute("ALTER TABLE " + SCHEMA
                    + ".sensor ADD CONSTRAINT sensor_type_check CHECK (type IN ('TEMPERATURE','HUMIDITY','SOIL_MOISTURE'))");
            db.createStatement().execute("INSERT INTO " + SCHEMA + ".zone(code) VALUES ('TEST-PRE-IOTLAB-LEGACY')");
            db.createStatement()
                    .execute("INSERT INTO " + SCHEMA + ".sensor(type,unit,zone_id) VALUES ('TEMPERATURE','°C',1)");
            db.createStatement().execute("INSERT INTO " + SCHEMA
                    + ".sensor_reading(record_at,value,sensor_id) VALUES ('2026-10-11T11:15:48.888Z',17.5,1)");
        }
        HistoricalJpaFixture.model(SCHEMA, false);
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> SCHEMA);
        remote = new Server();
        remote.route("/token", e -> respond(e, 200, "{\"access_token\":\"TEST-db-token\",\"expires_in\":1800}"));
        remote.route("/observations/dataStreamIds/byRange", e -> {
            Map<String, String> query = new HashMap<>();
            for (String part : e.getRequestURI().getRawQuery().split("&")) {
                var pair = part.split("=", 2);
                query.put(pair[0], URLDecoder.decode(pair[1], StandardCharsets.UTF_8));
            }
            Instant from = Instant.parse(query.get("startTime")), to = Instant.parse(query.get("endTime"));
            int skip = Integer.parseInt(query.get("skip")), top = Integer.parseInt(query.get("top"));
            Set<String> streams = new HashSet<>();
            for (var id : JSON.readTree(e.getRequestBody().readAllBytes())) {
                streams.add(Long.toString(id.asLong()));
            }
            var eligible = remoteRows.stream().filter(r -> streams.contains(r.dataStreamId())).filter(r -> {
                var time = ObservationResultParser.timestamp(r.resultTime());
                return !time.isBefore(from) && !time.isAfter(to);
            }).sorted(Comparator
                    .comparing((IotLabClient.Observation r) -> ObservationResultParser.timestamp(r.resultTime()))
                    .reversed()).toList();
            var payload = new LinkedHashMap<String, Object>();
            payload.put("count", eligible.size());
            payload.put("value", eligible.stream().skip(skip).limit(top).toList());
            respond(e, 200, JSON.writeValueAsString(payload));
        });
        remote.route("/stations/22",
                e -> respond(e, 200,
                        new String(IotLabDatabaseIntegrationTest.class
                                .getResourceAsStream("/iotlab/station22-sample.json").readAllBytes(),
                                StandardCharsets.UTF_8)));
        registry.add("iotlab.auth-url", () -> remote.base() + "/token");
        registry.add("iotlab.api-url", remote::base);
        registry.add("iotlab.username", () -> "TEST-db-user");
        registry.add("iotlab.password", () -> "TEST-db-password");
        registry.add("jwt.secret", () -> "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");
    }

    static Connection connection() throws SQLException {
        return TestDatabaseGuard.connection();
    }

    // Transaction pooling does not preserve SET search_path between statements. Never rely on it.
    static String sql(String value) {
        return value.replaceAll("(?i)(\\bfrom\\s+|\\bjoin\\s+)(sensor_reading|sensor|zone)\\b", "$1" + SCHEMA + ".$2")
                .replace("'sensor_reading'::regclass", "'" + SCHEMA + ".sensor_reading'::regclass")
                .replace("'iotlab_stream_mapping'::regclass", "'" + SCHEMA + ".iotlab_stream_mapping'::regclass");
    }

    @AfterAll
    static void cleanup() throws Exception {
        if (remote != null) {
            remote.close();
        }
        try (var db = connection()) {
            db.createStatement().execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
        }
    }

    @LocalServerPort
    int port;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    PlatformTransactionManager transactions;
    @Autowired
    FarmRepository farms;
    @Autowired
    ZoneRepository zones;
    @Autowired
    SensorRepository sensors;
    @Autowired
    SensorReadingRepository readings;
    @Autowired
    IotLabStreamMappingRepository mappings;
    @Autowired
    IotLabMappingProgressRepository progress;
    @Autowired
    IIotLabRunLogService runLog;
    @Autowired
    IIotLabAlertService alertEvaluation;
    @Autowired
    OverviewService overview;
    @Autowired
    AlertProperties alertProperties;
    @Autowired
    AlertRepository alerts;
    @Autowired
    TreeRepository trees;
    @Autowired
    IMoistureTrendService moisture;
    @Autowired
    MoistureTrendTool moistureTool;
    @Autowired
    IotLabRunLogRepository runLogs;
    @Autowired
    IotLabHealthNotificationRepository healthStates;
    @Autowired
    UserRepository accounts;
    @Autowired
    IotLabIngestService ingest;
    @Autowired
    CurrentUserContext users;
    @Autowired
    JwtService jwt;
    @Autowired
    IotLabProperties properties;
    @Autowired
    IotLabClient client;
    @Autowired
    IotLabExecutionGate gate;
    @Autowired
    SensorReadingQueryService queries;
    @Autowired
    SensorDataTool tool;
    @MockitoBean(name = "mqttClient")
    MqttClient mqtt;
    @MockitoBean
    NotificationSender notifications;
    @MockitoBean
    AgentChatService llm;
    @MockitoBean
    QdrantClient qdrant;
    @MockitoBean
    VectorStore vectorStore;
    @MockitoBean
    WeatherService weather;
    @MockitoSpyBean
    HardAlertRuleEngine hard;
    @MockitoSpyBean
    ThresholdPolicy thresholds;
    Sensor sensor;
    Zone zone;
    Long farmId;

    @BeforeEach
    void fixture() {
        properties.setEvaluateAlerts(false);
        alertProperties.setMinConsecutiveReadings(1);
        remoteRows = List.of();
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            var farm = farms.saveAndFlush(Farm.builder().name("TEST-IOTLAB").build());
            farmId = farm.getId();
            zone = zones.saveAndFlush(Zone.builder().code("TEST-IOTLAB-" + UUID.randomUUID())
                    .name("TEST-rice technical").farm(farm).build());
            sensor = new Sensor();
            sensor.setZone(zone);
            sensor.setType(SensorType.TEMPERATURE);
            sensor.setUnit("°C");
            sensor = sensors.saveAndFlush(sensor);
        });
        clearInvocations(hard, notifications, llm, thresholds);
    }

    IotLabStreamMapping mapped() {
        var m = mapping(104);
        m.setId(null);
        m.setZone(zone);
        return m;
    }

    String token(Role role) {
        var user = new User();
        user.setEnabled(true);
        user.setEmail("test-" + role.name().toLowerCase(Locale.ROOT) + "@example.invalid");
        user.setRole(role);
        user.setFarm(role == Role.OWNER ? Farm.builder().id(farmId).build() : null);
        var persisted = accounts.findByEmail(user.getEmail()).orElse(user);
        persisted.setFarm(user.getFarm());
        persisted.setPasswordHash("TEST-not-a-login-hash");
        accounts.saveAndFlush(persisted);
        return jwt.generateAccessToken(user);
    }

    HttpResponse<String> request(String method, String path, String body, Role role) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(30));
        if (role != null) {
            builder.header("Authorization", "Bearer " + token(role));
        }
        if (body != null) {
            builder.header("Content-Type", "application/json");
        }
        return HttpClient.newHttpClient()
                .send(builder.method(method,
                        body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body))
                        .build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void overviewCadenceUsesStoredSlowestMappingAndScopesToFarmIncludingDisabledMappings() {
        mappings.deleteAll();
        var first = mappings.saveAndFlush(mapped());
        var second = mapped();
        second.setStreamId(105L);
        second.setEnabled(false);
        second = mappings.saveAndFlush(second);
        var p1 = IotLabMappingProgress.fresh(first.getId());
        p1.setObservedCadenceMillis(1015598L);
        progress.saveAndFlush(p1);
        var p2 = IotLabMappingProgress.fresh(second.getId());
        p2.setObservedCadenceMillis(1056462L);
        progress.saveAndFlush(p2);
        var foreignFarm = farms.saveAndFlush(Farm.builder().name("TEST-DISPLAY-FOREIGN").build());
        var foreignZone = zones.saveAndFlush(
                Zone.builder().code("TEST-DISPLAY-FOREIGN-" + UUID.randomUUID()).farm(foreignFarm).build());
        var foreign = mapped();
        foreign.setStreamId(95L);
        foreign.setZone(foreignZone);
        foreign = mappings.saveAndFlush(foreign);
        var p3 = IotLabMappingProgress.fresh(foreign.getId());
        p3.setObservedCadenceMillis(9999999L);
        progress.saveAndFlush(p3);
        var values = progress.findObservedCadencesForFarm(farmId);
        assertThat(values).hasSize(1);
        assertThat(values.get(0).getZoneId()).isEqualTo(zone.getId());
        assertThat(values.get(0).getObservedCadenceMillis()).isEqualTo(1056462L);
        try (var scope = users.withIdentity(new CurrentUserContext.Identity("TEST-admin", Role.ADMIN, null, false))) {
            assertThat(overview.getOverview(farmId, null).zones().get(0).observedCadenceSeconds()).isEqualTo(1056.462);
        }
        mappings.deleteAll();
    }

    @Test
    void runLogPersistedRecentRunsNewestTwentyAndPrunedAfterThirtyDays() {
        runLogs.deleteAll();
        var now = Instant.now();
        var service = new IotLabRunLogService(runLogs, JSON, Clock.fixed(now, ZoneOffset.UTC));
        for (int i = 0; i < 25; i++) {
            service.recordReset(now.minusSeconds(100 - i), now.minusSeconds(99 - i), 104L);
        }
        var reloaded = new IotLabRunLogService(runLogs, JSON, Clock.fixed(now, ZoneOffset.UTC));
        assertThat(reloaded.recentRuns()).hasSize(20);
        assertThat(reloaded.recentRuns()).extracting(IotLabPoller.Run::startedAt)
                .isSortedAccordingTo(Comparator.reverseOrder());
        assertThat(reloaded.latest().orElseThrow().trigger()).isEqualTo(IotLabRunTrigger.RESET);
        assertThat(reloaded.latest().orElseThrow().statistics().perStream()).containsKey("104");
        service.recordReset(now.minus(Duration.ofDays(31)), now.minus(Duration.ofDays(31)), 104L);
        service.recordReset(now.minus(Duration.ofDays(30)), now.minus(Duration.ofDays(30)), 104L);
        new TransactionTemplate(transactions).executeWithoutResult(tx -> service.prune());
        assertThat(runLogs.count()).isEqualTo(26);
        runLogs.deleteAll();
    }

    @Test
    void healthNotifiedStateSurvivesDatabaseReloadAndRecovery() {
        var stored = mappings.saveAndFlush(mapped());
        stored.setLastResultTime(Instant.now().minus(Duration.ofHours(3)));
        stored = mappings.saveAndFlush(stored);
        var settings = new IotLabProperties();
        settings.setHealthNotify(true);
        var checker = new IotLabHealthService(settings, mappings, progress, healthStates, notifications, transactions,
                Clock.systemUTC());
        checker.check();
        var restarted = new IotLabHealthService(settings, mappings, progress, healthStates, notifications, transactions,
                Clock.systemUTC());
        restarted.check();
        verify(notifications, times(1)).send(contains("state=STALE"));
        assertThat(healthStates.findById(stored.getId()).orElseThrow().isNotified()).isTrue();
        stored.setLastResultTime(Instant.now());
        stored = mappings.saveAndFlush(stored);
        restarted.check();
        restarted.check();
        verify(notifications, times(1)).send(contains("RECOVERED"));
        healthStates.deleteById(stored.getId());
        mappings.delete(stored);
    }

    @Test
    void actualDdlUpdateCreatesNullableColumnsUniqueConstraintAndAcceptsLegacyNullRows() {
        assertThat(jdbc.queryForObject(
                "select count(*) from information_schema.columns where table_schema=? and table_name='sensor_reading' and column_name in ('source','external_id') and is_nullable='YES'",
                Integer.class, SCHEMA)).isEqualTo(2);
        assertThat(jdbc.queryForObject(sql(
                "select count(*) from pg_constraint where conrelid='sensor_reading'::regclass and contype='u' and pg_get_constraintdef(oid)='UNIQUE (source, external_id)'"),
                Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject(sql(
                "select count(*) from sensor_reading r join sensor s on r.sensor_id=s.id join zone z on s.zone_id=z.id where z.code='TEST-PRE-IOTLAB-LEGACY' and r.source is null and r.external_id is null and r.value=17.5 and r.record_at='2026-10-11T11:15:48.888Z'"),
                Integer.class)).isEqualTo(1);
        for (int i = 0; i < 2; i++) {
            var legacy = new SensorReading();
            legacy.setSensor(sensor);
            legacy.setValue(27.0);
            legacy.setRecordAt(NOW);
            readings.saveAndFlush(legacy);
        }
        assertThat(jdbc.queryForObject(
                sql("select count(*) from sensor_reading where sensor_id=? and source is null and external_id is null"),
                Integer.class, sensor.getId())).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                sql("select relrowsecurity from pg_class where oid='iotlab_stream_mapping'::regclass"), Boolean.class))
                .isTrue();
        String external = "TEST-db-constraint-" + UUID.randomUUID();
        for (int i = 0; i < 2; i++) {
            var row = new SensorReading();
            row.setSensor(sensor);
            row.setSource("IOTLAB");
            row.setExternalId(external);
            row.setValue(1.0);
            row.setRecordAt(NOW);
            if (i == 0) {
                readings.saveAndFlush(row);
            } else {
                assertThatThrownBy(() -> readings.saveAndFlush(row))
                        .isInstanceOf(DataIntegrityViolationException.class);
            }
        }
    }

    @Test
    void conversationPrivacyUsesExplicitTestSchemaWithoutChangingSearchPath() throws Exception {
        try (var db = connection()) {
            db.setAutoCommit(false);
            try {
                var isolatedJdbc = new JdbcTemplate(new SingleConnectionDataSource(db, true));
                var schema = mock(EntityManagerFactory.class);
                when(schema.getProperties()).thenReturn(Map.of("hibernate.default_schema", SCHEMA));
                new ConversationDatabasePrivacy(schema, isolatedJdbc).afterPropertiesSet();
                for (String table : List.of("agent_conversation", "agent_message")) {
                    String relation = SCHEMA + "." + table;
                    assertThat(isolatedJdbc.queryForObject("select relrowsecurity from pg_class where oid=?::regclass",
                            Boolean.class, relation)).isTrue();
                    assertThat(isolatedJdbc.queryForObject(
                            "select count(*) from pg_class c cross join lateral aclexplode(c.relacl) a where c.oid=?::regclass and (a.grantee=0 or a.grantee in (select oid from pg_roles where rolname in ('anon','authenticated')))",
                            Integer.class, relation)).isZero();
                }
            } finally {
                db.rollback();
            }
        }
    }

    @Test
    void realPersistenceIsIdempotentPreservesSourceTimeAndOrdering() {
        String suffix = UUID.randomUUID().toString();
        var m = mapped();
        var rows = List.of(row("TEST-new-" + suffix, "26.4 °C", NOW),
                row("TEST-old-" + suffix, "25 °C", NOW.minusSeconds(60)));
        var first = ingest.ingest(m, rows);
        var second = ingest.ingest(m, rows);
        assertThat(first.stats().inserted()).isEqualTo(2);
        assertThat(second.stats().inserted()).isZero();
        assertThat(second.stats().duplicates()).isEqualTo(2);
        var times = jdbc.query(sql("select record_at from sensor_reading where sensor_id=? order by id"),
                (rs, n) -> rs.getTimestamp(1).toInstant(), sensor.getId());
        assertThat(times).containsExactly(NOW.minusSeconds(60), NOW);
        verifyNoInteractions(hard, notifications, llm, thresholds);
    }

    @Test
    void concurrentDuplicateInsertsUseDatabaseProtectionWithoutPoisoningTransactions() throws Exception {
        var m = mapped();
        var input = List.of(row("TEST-race-" + UUID.randomUUID(), "26.4 °C", NOW));
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            Callable<IotLabIngestService.Result> task = () -> {
                start.await();
                return ingest.ingest(m, input);
            };
            var a = pool.submit(task);
            var b = pool.submit(task);
            start.countDown();
            var first = a.get(20, TimeUnit.SECONDS);
            var second = b.get(20, TimeUnit.SECONDS);
            assertThat(first.stats().inserted() + second.stats().inserted()).isEqualTo(1);
            assertThat(first.stats().duplicates() + second.stats().duplicates()).isEqualTo(1);
            assertThat(first.stats().errors() + second.stats().errors()).isZero();
        } finally {
            pool.shutdownNow();
        }
        assertThat(ingest.ingest(m, List.of(row("TEST-after-race-" + UUID.randomUUID(), "27 °C", NOW.plusSeconds(1))))
                .stats().inserted()).isEqualTo(1);
    }

    @Test
    void overviewSensorDataHistoryAndHourlyAggregatesIncludeIoTValuesAndRetainMqtt() {
        var legacy = new SensorReading();
        legacy.setSensor(sensor);
        legacy.setValue(27.0);
        legacy.setRecordAt(NOW.minusSeconds(60));
        readings.saveAndFlush(legacy);
        String external = "TEST-visible-" + UUID.randomUUID();
        ingest.ingest(mapped(), List.of(row(external, "29 °C", NOW)));
        var lab = readings.findBySourceAndExternalId("IOTLAB", external).orElseThrow();
        assertThat(readings.findBySensorZoneCodeAndSensorTypeOrderByRecordAtAsc(zone.getCode(), SensorType.TEMPERATURE))
                .extracting(SensorReading::getValue).containsExactly(27.0, 29.0);
        assertThat(readings.findBySensorZoneCodeAndSensorTypeAndRecordAtGreaterThanEqualOrderByRecordAtAsc(
                zone.getCode(), SensorType.TEMPERATURE, NOW.minusSeconds(100))).hasSize(2);
        assertThat(readings.findBySensorZoneCodeAndSensorTypeAndRecordAtLessThanEqualOrderByRecordAtAsc(zone.getCode(),
                SensorType.TEMPERATURE, NOW)).hasSize(2);
        assertThat(readings.findBySensorZoneCodeAndSensorTypeAndRecordAtBetweenOrderByRecordAtAsc(zone.getCode(),
                SensorType.TEMPERATURE, NOW.minusSeconds(100), NOW)).hasSize(2);
        assertThat(readings.findBySensorZoneCodeAndSensorTypeAndRecordAtBetweenOrderByRecordAtAsc(zone.getCode(),
                SensorType.TEMPERATURE, NOW.minusSeconds(100), NOW, PageRequest.of(0, 10))).hasSize(2);
        // Insert older backfill AFTER the latest row: ID must not define latest.
        ingest.ingest(mapped(), List.of(row("TEST-older-" + UUID.randomUUID(), "20 °C", NOW.minusSeconds(3600))));
        assertThat(readings
                .findFirstBySensorZoneCodeAndSensorTypeOrderByRecordAtDesc(zone.getCode(), SensorType.TEMPERATURE)
                .orElseThrow().getId()).isEqualTo(lab.getId());
        assertThat(readings.findLatestReadingsForFarm(farmId)).extracting(SensorReading::getId)
                .containsExactly(lab.getId());
        assertThat(readings.findLatestReadingsPerSensor()).filteredOn(r -> r.getSensor().getId().equals(sensor.getId()))
                .extracting(SensorReading::getId).containsExactly(lab.getId());
        try (var scope = users.withIdentity(new CurrentUserContext.Identity("TEST-admin", Role.ADMIN, null, false))) {
            assertThat(tool.getSensorData(zone.getCode()).temperature()).isEqualTo(29.0);
            assertThat(tool.getSensorData(zone.getCode()).temperatureRecordedAt()).isEqualTo(NOW);
            assertThat(overview.getOverview(farmId, null).zones().get(0).metrics().temperature().value())
                    .isEqualTo(29.0);
            assertThat(overview.getOverview(farmId, null).zones().get(0).metrics().temperature().recordedAt())
                    .isEqualTo(NOW);
        }
        verifyNoInteractions(notifications, llm);
        sensor.setType(SensorType.SOIL_MOISTURE);
        sensor = sensors.saveAndFlush(sensor);
        assertThat(readings.findSoilMoistureHourlyAveragesForFarm(farmId, NOW.minusSeconds(100)))
                .extracting(ZoneSoilMoistureTrendProjection::getV).containsExactly(27.0, 29.0);
        assertThat(readings.findSoilMoistureHourlyAveragesSince(NOW.minusSeconds(100)))
                .filteredOn(p -> p.getZoneId().equals(zone.getId())).extracting(ZoneSoilMoistureTrendProjection::getV)
                .containsExactly(27.0, 29.0);
    }

    @Test
    void moistureTrendToolAndBacktestUseIoTSoilReadings() {
        sensor.setType(SensorType.SOIL_MOISTURE);
        sensor.setUnit("%");
        sensor = sensors.saveAndFlush(sensor);
        var tree = new Tree();
        tree.setZone(zone);
        tree.setGrowthStage(GrowthStage.PHAT_TRIEN_TRAI);
        trees.saveAndFlush(tree);
        var mapping = mapped();
        mapping.setSensorType(SensorType.SOIL_MOISTURE);
        mapping.setExpectedUnit("%");
        Instant now = Instant.now().minusSeconds(5).truncatedTo(ChronoUnit.MILLIS);
        var rows = new ArrayList<IotLabClient.Observation>();
        for (int i = 0; i < 145; i++) {
            rows.add(row("TEST-soil-" + zone.getId() + "-" + i, (80 - i * .1) + " %",
                    now.minusSeconds((144L - i) * 1056)));
        }
        assertThat(ingest.ingest(mapping, rows).stats().inserted()).isEqualTo(145);
        try (var scope = users.withIdentity(new CurrentUserContext.Identity("TEST-admin", Role.ADMIN, null, false))) {
            var output = (MoistureTrendResult) moistureTool.getMoistureTrend(zone.getCode(), 48);
            assertThat(output.currentValue()).isEqualTo(65.6);
            assertThat(output.currentReadingAt()).isEqualTo(now.truncatedTo(ChronoUnit.MICROS));
            assertThat(output.dataQuality().pointsInWindow()).isEqualTo(145);
            var backtest = moisture.backtest(new Request(zone.getCode(), now.minusSeconds(12 * 3600), now, 6.0));
            assertThat(backtest.steps()).isEqualTo(3);
            assertThat(backtest.predictions()).isPositive();
            assertThat(tool.getSensorData(zone.getCode()).soilMoisture()).isEqualTo(65.6);
        }
        verifyNoInteractions(hard, notifications, llm);
    }

    private IotLabPoller alertPoller(Instant now, List<IotLabClient.Observation> rows) {
        var fake = mock(IotLabClient.class);
        when(fake.fetchObservations(anyList(), any(), any(), anyInt(), anyInt())).thenAnswer(call -> {
            int top = call.getArgument(3), skip = call.getArgument(4);
            return new IotLabClient.Page(rows.size(), rows.stream().skip(skip).limit(top).toList(), null);
        });
        return new IotLabPoller(properties, fake, ingest, mappings, gate, Clock.fixed(now, ZoneOffset.UTC), progress,
                runLog, alertEvaluation);
    }

    private void enableAlertMapping() {
        mappings.deleteAll();
        mappings.saveAndFlush(mapped());
        properties.setEvaluateAlerts(true);
    }

    @Test
    void manualBackfillOf2000HistoricalRowsCreatesZeroAlertsAndZeroNotifications() {
        enableAlertMapping();
        Instant now = Instant.now();
        var rows = new ArrayList<IotLabClient.Observation>();
        for (int i = 0; i < 2000; i++) {
            rows.add(row("TEST-history-" + zone.getId() + "-" + i, "35 °C", now.minusSeconds(216000 - 60L * i)));
        }
        var run = alertPoller(now, rows).synchronize(3);
        assertThat(run.statistics().inserted()).isEqualTo(2000);
        assertThat(run.outcome()).isEqualTo("COMPLETED");
        assertThat(alerts.findByZoneIdAndSourceAndTypeAndResolvedFalse(zone.getId(), AlertSource.HARD, "TEMPERATURE"))
                .isEmpty();
        verifyNoInteractions(hard, notifications, llm);
    }

    @Test
    void freshNewestOutOfRangeRaisesOneRepeatDeduplicatesAndBackInRangeAutoResolves() {
        enableAlertMapping();
        Instant now = Instant.now();
        var rows = List.of(row("TEST-fresh-" + zone.getId(), "35 °C", now.minusSeconds(20)),
                row("TEST-old-fault-" + zone.getId(), "999 °C", now.minusSeconds(7200)));
        var poller = alertPoller(now, rows);
        assertThat(poller.synchronize(1).statistics().inserted()).isEqualTo(2);
        assertThat(alerts.findByZoneIdAndSourceAndTypeAndResolvedFalse(zone.getId(), AlertSource.HARD, "TEMPERATURE"))
                .hasSize(1);
        verify(hard, times(1)).check(any(), argThat(r -> r.getValue().equals(35.0)));
        verify(notifications, times(1)).send(anyString());
        assertThat(poller.synchronize(1).statistics().inserted()).isZero();
        verify(notifications, times(1)).send(anyString());
        alertPoller(now, List.of(row("TEST-recovery-" + zone.getId(), "27 °C", now.minusSeconds(1)))).synchronize(1);
        assertThat(alerts.findByZoneIdAndSourceAndTypeAndResolvedFalse(zone.getId(), AlertSource.HARD, "TEMPERATURE"))
                .isEmpty();
        verify(notifications, times(1)).send(anyString());
        verifyNoInteractions(llm);
    }

    @Test
    void resumedWindowEndingWithEmptySegmentEvaluatesItsFreshPersistedCheckpoint() {
        enableAlertMapping();
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        var stored = mappings.findByEnabledTrueOrderByStreamIdAsc().get(0);
        ingest.ingest(stored, List.of(row("TEST-resumed-" + zone.getId(), "35 °C", now.minusSeconds(300))));
        stored.setLastResultTime(now.minusSeconds(300));
        stored.setPendingFrom(now.minusSeconds(180));
        stored.setPendingTo(now);
        stored.setPendingEnd(now);
        mappings.saveAndFlush(stored);
        var state = IotLabMappingProgress.fresh(stored.getId());
        state.setObservedCadenceMillis(1015000L);
        progress.saveAndFlush(state);
        assertThat(alertPoller(now, List.of()).synchronize(null).outcome()).isEqualTo("COMPLETED");
        verify(hard, times(1)).check(any(), argThat(r -> r.getValue().equals(35.0)));
        verify(notifications, times(1)).send(anyString());
    }

    @Test
    void flagFalsePersistsFreshViolationWithoutAnyEvaluation() {
        enableAlertMapping();
        properties.setEvaluateAlerts(false);
        Instant now = Instant.now();
        var run = alertPoller(now, List.of(row("TEST-flag-off-" + zone.getId(), "35 °C", now.minusSeconds(1))))
                .synchronize(1);
        assertThat(run.statistics().inserted()).isEqualTo(1);
        verifyNoInteractions(hard, notifications, llm);
    }

    @Test
    void debounceN2NeedsTwoReadingsAndIncludesMixedMqttAndIoTProvenance() {
        enableAlertMapping();
        alertProperties.setMinConsecutiveReadings(2);
        Instant now = Instant.now();
        var mqtt = new SensorReading();
        mqtt.setSensor(sensor);
        mqtt.setValue(27.0);
        mqtt.setRecordAt(now.minusSeconds(90));
        readings.saveAndFlush(mqtt);
        alertPoller(now, List.of(row("TEST-first-out-" + zone.getId(), "35 °C", now.minusSeconds(60)))).synchronize(1);
        verifyNoInteractions(notifications);
        var nextMqtt = new SensorReading();
        nextMqtt.setSensor(sensor);
        nextMqtt.setValue(35.0);
        nextMqtt.setRecordAt(now.minusSeconds(30));
        nextMqtt = readings.saveAndFlush(nextMqtt);
        hard.check(sensor, nextMqtt);
        verify(notifications, times(1)).send(anyString());
        assertThat(alerts.findByZoneIdAndSourceAndTypeAndResolvedFalse(zone.getId(), AlertSource.HARD, "TEMPERATURE"))
                .hasSize(1);
        var recovered = new SensorReading();
        recovered.setSensor(sensor);
        recovered.setValue(27.0);
        recovered.setRecordAt(now);
        recovered = readings.saveAndFlush(recovered);
        hard.check(sensor, recovered);
        assertThat(alerts.findByZoneIdAndSourceAndTypeAndResolvedFalse(zone.getId(), AlertSource.HARD, "TEMPERATURE"))
                .isEmpty();
    }

    @Test
    void runningBackendAdminSyncTwiceStatusValidationAndAuthorizationGiveSanitizedEvidence() throws Exception {
        mappings.deleteAll(); // Test schema only; no application mappings are seeded.
        String mappingBody = "{\"streamId\":104,\"stationId\":22,\"zoneId\":" + zone.getId()
                + ",\"sensorType\":\"TEMPERATURE\",\"expectedSensorId\":1,\"expectedUnit\":\"°C\",\"enabled\":true}";
        assertThat(request("PUT", "/api/admin/iotlab/mappings", mappingBody, Role.ADMIN).statusCode()).isEqualTo(200);
        var timestamp = Instant.now().minusSeconds(60).truncatedTo(ChronoUnit.MILLIS);
        String suffix = UUID.randomUUID().toString();
        remoteRows = List.of(row("TEST-http-new-" + suffix, "26.4 °C", timestamp),
                row("TEST-http-old-" + suffix, "25 °C", timestamp.minusSeconds(1015)));
        var first = request("POST", "/api/admin/iotlab/sync?days=3", null, Role.ADMIN);
        var second = request("POST", "/api/admin/iotlab/sync?days=3", null, Role.ADMIN);
        assertThat(first.statusCode()).isEqualTo(200);
        assertThat(second.statusCode()).isEqualTo(200);
        var firstJson = JSON.readTree(first.body());
        var secondJson = JSON.readTree(second.body());
        assertThat(firstJson.path("statistics").path("inserted").asInt()).isEqualTo(2);
        assertThat(secondJson.path("statistics").path("inserted").asInt()).isZero();
        assertThat(secondJson.path("statistics").path("duplicates").asInt()).isEqualTo(2);
        var status = request("GET", "/api/admin/iotlab/status", null, Role.ADMIN);
        assertThat(status.statusCode()).isEqualTo(200);
        assertThat(status.body()).doesNotContain("TEST-db-password", "TEST-db-token", "Authorization", "password");
        var validate = request("POST", "/api/admin/iotlab/mappings/validate", null, Role.ADMIN);
        assertThat(validate.statusCode()).isEqualTo(200);
        assertThat(validate.body()).contains("MATCH");
        assertThat(request("GET", "/api/admin/iotlab/status", null, Role.OWNER).statusCode()).isEqualTo(403);
        assertThat(request("GET", "/api/admin/iotlab/status", null, null).statusCode()).isEqualTo(401);
        var saved = jdbc.queryForMap(sql(
                "select count(*) as rows,min(record_at) as earliest,max(record_at) as latest from sensor_reading where sensor_id=? and source='IOTLAB'"),
                sensor.getId());
        assertThat(((Number) saved.get("rows")).intValue()).isEqualTo(2);
        verifyNoInteractions(hard, notifications, llm, thresholds);
        Path evidence = Path.of("verification/reading-display/database-http-evidence.json");
        Files.createDirectories(evidence.getParent());
        var output = new LinkedHashMap<String, Object>();
        output.put("evidenceType", "SYNTHETIC LOCAL HTTP + REAL POSTGRESQL, NOT LIVE IOTLAB");
        output.put("schema", SCHEMA);
        output.put("firstSync", firstJson);
        output.put("secondSync", secondJson);
        output.put("status", JSON.readTree(status.body()));
        output.put("mappingValidation", JSON.readTree(validate.body()));
        output.put("database", saved);
        output.put("ownerStatus", 403);
        output.put("anonymousStatus", 401);
        output.put("hardAlertInvocations", 0);
        output.put("notificationInvocations", 0);
        output.put("llmInvocations", 0);
        output.put("durianThresholdInvocations", 0);
        Files.writeString(evidence, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(output));
        System.out.println(
                "LOCAL BACKEND VERIFIED: first inserted=2, second inserted=0 duplicates=2; DB rows=2; ADMIN=200 OWNER=403 anonymous=401; SAVE-ONLY calls=0");
    }

    @Test
    void persistedBlockedWindowSurvivesReloadAndHttpResetPreservesReadingsAndEnforces401403() throws Exception {
        progress.deleteAll();
        mappings.deleteAll();
        var mapping = mappings.saveAndFlush(mapped());
        var admin = accounts.findByEmail("test-admin@example.invalid").orElseGet(() -> {
            var u = new User();
            u.setEmail("test-admin@example.invalid");
            u.setRole(Role.ADMIN);
            u.setPasswordHash("TEST-not-a-login-hash");
            return accounts.saveAndFlush(u);
        });
        var fake = mock(IotLabClient.class);
        Instant now = Instant.now();
        when(fake.fetchObservations(anyList(), any(), any(), anyInt(), anyInt())).thenReturn(
                new IotLabClient.Page(1, List.of(row("TEST-future-block", "1 °C", now.plusSeconds(600))), null));
        for (int attempt = 0; attempt < 3; attempt++) {
            new IotLabPoller(properties, fake, ingest, mappings, gate, Clock.fixed(now, ZoneOffset.UTC), progress,
                    runLog, alertEvaluation).synchronize(1);
        }
        var blocked = progress.findById(mapping.getId()).orElseThrow();
        assertThat(blocked.getBlockedSince()).isNotNull();
        assertThat(blocked.getConsecutiveFailures()).isEqualTo(3);
        new IotLabPoller(properties, fake, ingest, mappings, gate, Clock.systemUTC(), progress, runLog, alertEvaluation)
                .synchronize(1);
        verify(fake, times(3)).fetchObservations(anyList(), any(), any(), anyInt(), anyInt());
        long count = readings.count();
        String path = "/api/admin/iotlab/mappings/" + mapping.getId() + "/reset-progress";
        String body = JSON.writeValueAsString(Map.of("from", now.minusSeconds(86400).toString()));
        assertThat(request("POST", path, body, null).statusCode()).isEqualTo(401);
        assertThat(request("POST", path, body, Role.OWNER).statusCode()).isEqualTo(403);
        var response = request("POST", path, body, Role.ADMIN);
        assertThat(response.statusCode()).isEqualTo(200);
        var loaded = mappings.findById(mapping.getId()).orElseThrow();
        assertThat(loaded.getPendingFrom()).isNull();
        assertThat(loaded.getPendingTo()).isNull();
        assertThat(loaded.getPendingEnd()).isNull();
        assertThat(loaded.getLastError()).isNull();
        var reset = progress.findById(mapping.getId()).orElseThrow();
        assertThat(reset.getBlockedSince()).isNull();
        assertThat(reset.getConsecutiveFailures()).isZero();
        assertThat(reset.getRestartFrom()).isEqualTo(IotLabTimeWindow.floor(now.minusSeconds(86400)));
        assertThat(readings.count()).isEqualTo(count);
        assertThat(jdbc.queryForObject("select relrowsecurity from pg_class where oid=?::regclass", Boolean.class,
                SCHEMA + ".iotlab_mapping_progress")).isTrue();
        assertThat(jdbc.queryForObject(
                "select has_table_privilege('anon',?,'SELECT') or has_table_privilege('authenticated',?,'SELECT')",
                Boolean.class, SCHEMA + ".iotlab_mapping_progress", SCHEMA + ".iotlab_mapping_progress")).isFalse();
        verifyNoInteractions(hard, notifications, llm, thresholds);
    }

    @Test
    void durableBackfillCursorSurvivesReloadAndCompletesOlderObservationsAtPageLimit() {
        mappings.deleteAll();
        var persisted = mappings.saveAndFlush(mapped());
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        String suffix = UUID.randomUUID().toString();
        remoteRows = List.of(row("TEST-cursor-new-" + suffix, "26 °C", now.minusSeconds(60)),
                row("TEST-cursor-mid-" + suffix, "25 °C", now.minus(Duration.ofDays(1))),
                row("TEST-cursor-old-" + suffix, "24 °C", now.minus(Duration.ofDays(2))));
        int page = properties.getPageSize(), limit = properties.getMaxPagesPerRun();
        properties.setPageSize(1);
        properties.setMaxPagesPerRun(1);
        try {
            var first = new IotLabPoller(properties, client, ingest, mappings, gate, Clock.systemUTC(), progress,
                    runLog, alertEvaluation).synchronize(3);
            assertThat(first.outcome()).isEqualTo("INCOMPLETE");
            var loaded = mappings.findById(persisted.getId()).orElseThrow();
            assertThat(loaded.getLastResultTime()).isNull();
            assertThat(loaded.getPendingFrom()).isNotNull();
            assertThat(loaded.getPendingEnd()).isBefore(loaded.getPendingTo());
            Instant originalFrom = loaded.getPendingFrom();
            int runs = 1;
            while (loaded.getPendingFrom() != null && runs < 20) {
                // Fresh poller and repository reload on every run simulate lost in-memory state.
                new IotLabPoller(properties, client, ingest, mappings, gate, Clock.systemUTC(), progress, runLog,
                        alertEvaluation).synchronize(null);
                loaded = mappings.findById(persisted.getId()).orElseThrow();
                runs++;
            }
            assertThat(loaded.getPendingFrom()).isNull();
            assertThat(loaded.getLastSuccessAt()).isNotNull();
            assertThat(loaded.getLastResultTime()).isEqualTo(now.minusSeconds(60));
            assertThat(jdbc.queryForObject(
                    sql("select count(*) from sensor_reading where source='IOTLAB' and sensor_id=?"), Integer.class,
                    sensor.getId())).isEqualTo(3);
            assertThat(originalFrom).isBefore(now.minus(Duration.ofDays(2)));
            verifyNoInteractions(hard, notifications, llm, thresholds);
            System.out.println("DURABLE BACKFILL VERIFIED: pageSize=1 maxPages=1; completed in " + runs
                    + " runs; all 3 timestamps saved including oldest; no alert/notification/LLM/threshold calls");
        } finally {
            properties.setPageSize(page);
            properties.setMaxPagesPerRun(limit);
        }
    }
}
