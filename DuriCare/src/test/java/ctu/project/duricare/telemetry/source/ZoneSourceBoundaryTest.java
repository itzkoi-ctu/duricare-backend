package ctu.project.duricare.telemetry.source;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongFunction;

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
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.farm.dto.ZoneRequest;
import ctu.project.duricare.farm.dto.ZoneResponse;
import ctu.project.duricare.farm.layout.config.FarmVisualSettings;
import ctu.project.duricare.farm.repository.FarmRepository;
import ctu.project.duricare.farm.repository.TreeRepository;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.farm.service.ZoneService;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.iotlab.client.IotLabClient;
import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabStreamMapping;
import ctu.project.duricare.telemetry.iotlab.service.IotLabAcquisitionBridge;
import ctu.project.duricare.telemetry.iotlab.service.IotLabIngestService;
import ctu.project.duricare.telemetry.iotlab.service.IotLabReadingWriter;
import ctu.project.duricare.telemetry.mqtt.service.MqttRoutingValidator;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;
import ctu.project.duricare.telemetry.repository.SensorRepository;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.dto.SourceDtos;
import ctu.project.duricare.telemetry.source.exception.ZoneSourceFailure;
import ctu.project.duricare.telemetry.source.repository.SourceAssignmentRepository;
import ctu.project.duricare.telemetry.source.repository.SourceDiscoveryRepository;
import ctu.project.duricare.telemetry.source.repository.SourceNodeRepository;
import ctu.project.duricare.telemetry.source.repository.SourceProviderRepository;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;
import ctu.project.duricare.telemetry.source.repository.SourceStreamRepository;
import ctu.project.duricare.telemetry.source.service.SourceDiscoveryService;
import ctu.project.duricare.telemetry.source.service.SourceRegistryService;
import ctu.project.duricare.telemetry.source.service.ZoneSourceCodec;
import ctu.project.duricare.telemetry.source.service.ZoneSourceCodecTestAccess;
import ctu.project.duricare.telemetry.source.service.ZoneSourceService;
import ctu.project.duricare.telemetry.source.service.ZoneSourceServiceTestAccess;
import ctu.project.duricare.testing.IsolatedDatabaseTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.filter;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.endsWith;
import static org.mockito.Mockito.isNotNull;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Field/kind protocol matrix and real HTTP-dispatch fixture; no real endpoints. */
@IsolatedDatabaseTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ZoneSourceBoundaryTest {
    ZoneSourceCompletionTest c;
    ZoneSourceProtocolSupport s;
    ZoneSourceProtocolSupport.Fixture f;
    @BeforeAll
    void start() throws Exception {
        c = new ZoneSourceCompletionTest();
        c.start();
        s = c.s;
        f = c.f;
    }
    @AfterAll
    void stop() {
        c.stop();
    }
    @BeforeEach
    void reset() {
        s.trace.reset();
        c.web();
    }
    @AfterEach
    void evidence(TestInfo info) throws Exception {
        s.save("boundary-" + info.getDisplayName());
        s.trace.reset();
    }
    @ParameterizedTest
    @ValueSource(strings = {"REGISTER_NODE", "REGISTER_STREAM", "ASSIGN", "REPLACE", "DISABLE"})
    void everyKindRequiredFieldsNullEmptyOverflowAndReasonBoundsHaveZeroEffects(String kind) throws Exception {
        var t = f.target();
        Map<String, Object> body;
        if (kind.equals("REGISTER_NODE")) {
            body = s.node(t);
        } else if (kind.equals("REGISTER_STREAM")) {
            body = ZoneSourceServiceTestAccess.map("contractVersion", "ZS-1", "operationId",
                    UUID.randomUUID().toString(), "kind", kind, "reason", "TEST-kind", "providerId", "" + t.provider(),
                    "mqttTopic", "durian/" + t.code() + "/sensors", "externalId", "TEST-stream", "sensorType",
                    "TEMPERATURE");
        } else if (kind.equals("DISABLE") || kind.equals("REPLACE")) {
            try (var a = f.admin()) {
                f.service.command(f.command(f.assign(t, t.stream())));
            }
            body = kind.equals("DISABLE")
                    ? s.disable(t, t.stream(), f.assignment(t.stream()), 1)
                    : s.replace(t, t.stream(), f.assignment(t.stream()), f.second(t, true));
        } else {
            body = f.assign(t, t.stream());
        }
        String before = s.state();
        for (String field : List.of("reason", "operationId", "contractVersion", "kind")) {
            for (Object value : Arrays.asList(null, "", " ")) {
                var b = new LinkedHashMap<>(body);
                b.put(field, value);
                c.h.post(b, c.h.admin(), 400);
                assertThat(s.state()).isEqualTo(before);
            }
        }
        for (String field : body.keySet()) {
            if (field.endsWith("Id") || field.endsWith("Version")) {
                if (field.equals("operationId") || field.equals("externalId") || body.get(field) == null) {
                    continue;
                }
                for (String value : List.of("9223372036854775808", "-1", "1.0", "01")) {
                    var b = new LinkedHashMap<>(body);
                    b.put(field, value);
                    c.h.post(b, c.h.admin(), 400);
                    assertThat(s.state()).isEqualTo(before);
                }
            }
        }
        var tooLong = new LinkedHashMap<>(body);
        tooLong.put("reason", "r".repeat(1001));
        c.h.post(tooLong, c.h.admin(), 400);
        assertThat(s.state()).isEqualTo(before);
    }
    @Test
    void validMaximumBigintParsesWithoutCoercionAndMissingResourceIs404NotStorageFailure() throws Exception {
        var t = f.target();
        var b = s.node(t);
        b.put("providerId", "9223372036854775807");
        String before = s.state();
        c.h.post(b, c.h.admin(), 404);
        assertThat(s.state()).isEqualTo(before);
    }
    @Test
    void logicalZoneProvisioningCreatesOnlyOriginalTreeAndThreeSensors() {
        var t = f.target();
        var r = c.repos;
        var service = f.proxy(new ZoneService(r.getRepository(ZoneRepository.class),
                r.getRepository(FarmRepository.class), r.getRepository(TreeRepository.class),
                r.getRepository(SensorRepository.class), f.users, new FarmVisualSettings(false)));
        String code = "TEST-logical-" + UUID.randomUUID();
        ZoneResponse zone;
        try (var a = f.admin()) {
            zone = service.create(new ZoneRequest(t.farm(), code, "TEST", null, null, null, null));
        }
        var sensors = f.root.queryForList("SELECT id,type,unit FROM " + f.app + ".sensor WHERE zone_id=? ORDER BY id",
                zone.id());
        assertThat(sensors).hasSize(3);
        assertThat(sensors.stream().map(x -> x.get("type"))).containsExactlyInAnyOrder("TEMPERATURE", "HUMIDITY",
                "SOIL_MOISTURE");
        assertThat(
                f.root.queryForObject("SELECT count(*) FROM " + f.app + ".tree WHERE zone_id=?", Long.class, zone.id()))
                .isEqualTo(1);
        var temp = sensors.stream().filter(x -> x.get("type").equals("TEMPERATURE")).findFirst().orElseThrow();
        var target = new ZoneSourceIntegrationTest.Target(t.farm(), zone.id(), ((Number) temp.get("id")).longValue(),
                code, t.provider(), 0);
        SourceDtos.StreamResponse stream;
        try (var a = f.admin()) {
            stream = f.registry.createStream(new SourceDtos.StreamRequest(t.provider(), null,
                    "durian/" + code + "/sensors", "TEST-new", SensorType.TEMPERATURE));
            f.service.command(f.command(f.assign(target, stream.id())));
        }
        assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app + ".sensor WHERE zone_id=?", Long.class,
                zone.id())).isEqualTo(3);
        assertThat(
                f.root.queryForObject("SELECT count(*) FROM " + f.app + ".tree WHERE zone_id=?", Long.class, zone.id()))
                .isEqualTo(1);
    }
    @ParameterizedTest
    @ValueSource(strings = {"durian/+/sensors", "lab/+/measurements", "lab/TEST-FIXED/measurements"})
    void configuredTopicContractAllowsOnlyThreeOriginalMetricsAndDeviceMetadataStaysRegistryOnly(String filter) {
        var t = f.target();
        String zone = filter.contains("TEST-FIXED") ? "TEST-FIXED" : t.code();
        String topic = filter.replace("+", zone);
        var mqtt = new MqttRoutingValidator(filter);
        var schema = new SourceSchemaCheck(f.db.jdbc(), f.factory.getObject());
        var discovery = new SourceDiscoveryService(new SourceDiscoveryRepository(f.db.jdbc()), f.users,
                new FarmVisualSettings(true), new SourceIdentityProperties(true, false), schema, mqtt);
        var registry = f.proxy(new SourceRegistryService(c.repos.getRepository(SourceProviderRepository.class),
                c.repos.getRepository(SourceNodeRepository.class), c.repos.getRepository(SourceStreamRepository.class),
                f.users, schema, new SourceIdentityProperties(true, false), mqtt, f.clock));
        try (var a = f.admin()) {
            for (var type : SensorType.values()) {
                var st = registry.createStream(new SourceDtos.StreamRequest(t.provider(), null, topic,
                        "TEST-" + type + "-" + UUID.randomUUID(), type));
                assertThat(discovery.detail("" + st.id(), Map.of()).acquisitionSupport())
                        .isEqualTo(type.isMappingCreated() ? "REGISTRY_ONLY" : "LEGACY_MQTT_COMPATIBLE");
            }
            var node = registry.createNode(new SourceDtos.NodeRequest(t.provider(), "DEVICE", "TEST-device", null));
            var st = registry.createStream(
                    new SourceDtos.StreamRequest(t.provider(), node.id(), null, "TEMPERATURE", SensorType.TEMPERATURE));
            assertThat(discovery.detail("" + st.id(), Map.of()).acquisitionSupport()).isEqualTo("REGISTRY_ONLY");
        }
        assertThat(mqtt.rejection(topic, zone)).isNull();
        assertThat(mqtt.rejection(topic, zone.toLowerCase(Locale.ROOT))).isNotNull();
        for (String bad : List.of("lab/#", "+/+/sensors", "lab/+/+", "lab/+/measurements/extra")) {
            assertThatThrownBy(() -> new MqttRoutingValidator(bad)).isInstanceOf(IllegalArgumentException.class);
        }
    }
    @Test
    void providerNodeStreamIdentityIsImmutableAndDuplicateCommandsAreConflicts() {
        var t = f.target();
        String before = s.state();
        for (String sql : List.of("UPDATE " + f.app + ".source_provider SET code='OTHER' WHERE id=" + t.provider(),
                "UPDATE " + f.app + ".source_stream SET external_namespace='TOPIC:other/Z/sensors' WHERE id="
                        + t.stream())) {
            assertThatThrownBy(() -> f.root.execute(sql)).isInstanceOf(DataAccessException.class);
        }
        assertThat(s.state()).isEqualTo(before);
        try (var a = f.admin()) {
            var b = s.node(t);
            var first = f.service.command(f.command(b));
            var duplicate = new LinkedHashMap<>(b);
            duplicate.put("operationId", UUID.randomUUID().toString());
            assertThatThrownBy(() -> f.service.command(f.command(duplicate))).isInstanceOf(ZoneSourceFailure.class)
                    .extracting("code").isEqualTo("ZS_IDENTITY_CONFLICT");
            assertThat(f.service.command(f.command(b)).receipt().get("after")).isNotNull();
        }
    }
    @Test
    void ownerHistoricalMovedStreamNeverLeaksForeignCurrentTargetOrAdministrativeMetadata() throws Exception {
        var t = f.target();
        var other = f.target();
        var i = s.iot(t, true);
        long original = i.assignment();
        try (var a = f.admin()) {
            f.routing.assign(i.stream(), new SourceDtos.AssignmentRequest(other.sensor(), 1L, "C", null, null,
                    "TEST-foreign-reason", false));
        }
        String owner = c.h.token(s.account(Role.OWNER, t.farm()));
        String response = c.h.mvc.perform(get(c.h.history(t, t.sensor())).header("Authorization", "Bearer " + owner))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var body = ZoneSourceCodecTestAccess.JSON.readTree(response);
        assertThat(body.get("items").size()).isEqualTo(1);
        assertThat(body.get("items").get(0).get("assignmentId").asString()).isEqualTo("" + original);
        assertThat(response).doesNotContain("TEST-foreign-reason", other.code(), "latestAssignmentVersion", "mapping",
                "expectedExternalSensorId", "mqttTopic", "configRef", "createdBy", "closeAudit", "supersedes");
        c.h.mvc.perform(get(c.h.history(other, other.sensor())).header("Authorization", "Bearer " + owner))
                .andExpect(status().isForbidden());
    }
    @Test
    void dispatchedLoopbackIotlabResponseFinishesButCloseFencesEveryNewMetadataRow() throws Exception {
        var t = f.target();
        var i = s.iot(t, true);
        var mapping = new TransactionTemplate(f.manager).execute(tx -> {
            var m = f.em.find(IotLabStreamMapping.class, i.mapping());
            m.getZone().getCode();
            return m;
        });
        var r = c.repos;
        var legacy = mock(IotLabReadingWriter.class);
        var bridge = new IotLabAcquisitionBridge(new SourceIdentityProperties(true, false),
                r.getRepository(SourceAssignmentRepository.class), r.getRepository(SourceStreamRepository.class),
                r.getRepository(SourceNodeRepository.class), r.getRepository(SourceProviderRepository.class),
                c.writer(), f.clock);
        var ingest = new IotLabIngestService(r.getRepository(SensorReadingRepository.class),
                r.getRepository(SensorRepository.class), legacy, bridge);
        String first = "TEST-before-" + UUID.randomUUID();
        bridge.write(mapping, c.sensor(t.sensor()), first, 27, f.clock.instant().minusSeconds(100), "C");
        String saved = f.root.queryForObject(
                "SELECT to_jsonb(x)::text FROM " + f.app + ".sensor_reading x WHERE sensor_id=?", String.class,
                t.sensor());
        var reached = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        AtomicInteger auth = new AtomicInteger(), requests = new AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var serverPool = Executors.newCachedThreadPool();
        server.setExecutor(serverPool);
        server.createContext("/token", e -> {
            auth.incrementAndGet();
            byte[] b = "{\"access_token\":\"TEST-loopback\",\"expires_in\":3600}".getBytes();
            e.sendResponseHeaders(200, b.length);
            e.getResponseBody().write(b);
            e.close();
        });
        String event = "TEST-after-" + UUID.randomUUID();
        server.createContext("/api/observations/dataStreamIds/byRange", e -> {
            requests.incrementAndGet();
            e.getRequestBody().readAllBytes();
            reached.countDown();
            try {
                if (!release.await(4, TimeUnit.SECONDS)) {
                    throw new IOException("fixture release timeout");
                }
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
                throw new IOException(x);
            }
            byte[] b = ZoneSourceCodecTestAccess.JSON.writeValueAsBytes(
                    Map.of("count", 1, "value", List.of(Map.of("dataStreamId", mapping.getStreamId().toString(), "id",
                            event, "result", "27 C", "resultTime", f.clock.instant().minusSeconds(50).toString()))));
            e.sendResponseHeaders(200, b.length);
            e.getResponseBody().write(b);
            e.close();
        });
        server.start();
        var p = new IotLabProperties();
        p.setAuthUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/token");
        p.setApiUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/api");
        p.setUsername("TEST");
        p.setPassword("TEST");
        p.setRequestTimeout(Duration.ofSeconds(5));
        var client = new IotLabClient(p, HttpClient.newHttpClient(), ZoneSourceCodecTestAccess.JSON, f.clock);
        var worker = Executors.newSingleThreadExecutor();
        try {
            var call = worker.submit(() -> {
                var page = client.fetchObservations(List.of(mapping.getStreamId()), f.clock.instant().minusSeconds(200),
                        f.clock.instant(), 90, 0);
                return ingest.ingest(mapping, page.rows());
            });
            assertThat(reached.await(5, TimeUnit.SECONDS)).isTrue();
            try (var a = f.admin()) {
                f.service.command(f.command(s.disable(t, i.stream(), i.assignment(), 1)));
            }
            release.countDown();
            var out = call.get(6, TimeUnit.SECONDS);
            assertThat(out.stats().snapshot().errors()).isEqualTo(1);
            verifyNoInteractions(legacy);
            assertThat(auth.get()).isEqualTo(1);
            assertThat(requests.get()).isEqualTo(1);
            assertThat(f.root.queryForObject(
                    "SELECT to_jsonb(x)::text FROM " + f.app + ".sensor_reading x WHERE sensor_id=?", String.class,
                    t.sensor())).isEqualTo(saved);
        } finally {
            release.countDown();
            server.stop(0);
            serverPool.shutdownNow();
            worker.shutdownNow();
        }
    }
    @Test
    void sameProviderRawStreamRegistrationRaceReturnsOne201One409AndIndependentProviderCanReuse() throws Exception {
        var t = f.target();
        var i = s.unboundIot(t);
        long provider = f.root.queryForObject("SELECT provider_id FROM " + f.app + ".source_stream WHERE id=?",
                Long.class, i.stream());
        long first = f.root.queryForObject("SELECT node_id FROM " + f.app + ".source_stream WHERE id=?", Long.class,
                i.stream());
        long second;
        try (var a = f.admin()) {
            second = f.registry.createNode(new SourceDtos.NodeRequest(provider, "STATION", "102", null)).id();
        }
        String raw = "" + ZoneSourceProtocolSupport.RAW_STREAM.incrementAndGet();
        var ready = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        LongFunction<Callable<String>> command = node -> () -> {
            ready.await(4, TimeUnit.SECONDS);
            try (var a = f.admin()) {
                try {
                    var b = ZoneSourceServiceTestAccess.map("contractVersion", "ZS-1", "operationId",
                            UUID.randomUUID().toString(), "kind", "REGISTER_STREAM", "providerId", "" + provider,
                            "nodeId", "" + node, "externalId", raw, "sensorType", "TEMPERATURE", "reason", "TEST-race");
                    f.service.command(f.command(b));
                    return "201";
                } catch (ZoneSourceFailure e) {
                    return e.status() + ":" + e.code();
                }
            }
        };
        try {
            var a = pool.submit(command.apply(first));
            var b = pool.submit(command.apply(second));
            assertThat(List.of(a.get(6, TimeUnit.SECONDS), b.get(6, TimeUnit.SECONDS))).containsExactlyInAnyOrder("201",
                    "409:ZS_IDENTITY_CONFLICT");
        } finally {
            pool.shutdownNow();
        }
        var other = s.unboundIot(t);
        long independent = f.root.queryForObject("SELECT provider_id FROM " + f.app + ".source_stream WHERE id=?",
                Long.class, other.stream());
        long node = f.root.queryForObject("SELECT node_id FROM " + f.app + ".source_stream WHERE id=?", Long.class,
                other.stream());
        try (var a = f.admin()) {
            f.registry.createStream(new SourceDtos.StreamRequest(independent, node, null, raw, SensorType.TEMPERATURE));
        }
        assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app + ".source_stream WHERE external_id=?",
                Long.class, raw)).isEqualTo(2);
    }
    @ParameterizedTest
    @ValueSource(strings = {"acl", "guard", "rls"})
    void actualCatalogAclAndGuardDriftFailsClosedWithoutRepair(String mode) throws Exception {
        String change = mode.equals("acl")
                ? "GRANT DELETE ON " + f.db.receipts() + " TO " + f.role
                : mode.equals("guard")
                        ? "ALTER TABLE " + f.app + ".source_assignment DISABLE TRIGGER source_assignment_guard"
                        : "ALTER TABLE " + f.db.receipts() + " DISABLE ROW LEVEL SECURITY";
        String restore = mode.equals("acl")
                ? "REVOKE DELETE ON " + f.db.receipts() + " FROM " + f.role
                : mode.equals("guard")
                        ? "ALTER TABLE " + f.app + ".source_assignment ENABLE TRIGGER source_assignment_guard"
                        : "ALTER TABLE " + f.db.receipts() + " ENABLE ROW LEVEL SECURITY";
        String rows = s.state();
        f.root.execute(change);
        try {
            c.h.mvc.perform(get("/api/v2/admin/source-operations/" + UUID.randomUUID()).header("Authorization",
                    "Bearer " + c.h.admin())).andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.error").value("ZS_SCHEMA_NOT_READY"));
            assertThat(s.state()).isEqualTo(rows);
        } finally {
            f.root.execute(restore);
        }
        try (var a = f.admin()) {
            f.db.transaction(true, () -> {
                ZoneSourceServiceTestAccess.ready(f.service);
                return null;
            });
        }
    }
}
