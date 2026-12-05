package ctu.project.duricare.telemetry.source;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.alerting.service.HardAlertRuleEngine;
import ctu.project.duricare.farm.layout.config.FarmVisualSettings;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabStreamMappingRepository;
import ctu.project.duricare.telemetry.iotlab.service.IotLabSourceBindingService;
import ctu.project.duricare.telemetry.iotlab.service.IotLabReadingWriter;
import ctu.project.duricare.telemetry.mqtt.client.MqttMessageListener;
import ctu.project.duricare.telemetry.mqtt.config.MqttSoilSettings;
import ctu.project.duricare.telemetry.mqtt.dto.MqttSoilMetric;
import ctu.project.duricare.telemetry.mqtt.exception.MqttSoilFailure;
import ctu.project.duricare.telemetry.mqtt.repository.MqttSoilCatalog;
import ctu.project.duricare.telemetry.mqtt.repository.MqttSoilRepository;
import ctu.project.duricare.telemetry.mqtt.service.MqttIdentityAdapter;
import ctu.project.duricare.telemetry.mqtt.service.MqttPayloadDecoder;
import ctu.project.duricare.telemetry.mqtt.service.MqttRoutingValidator;
import ctu.project.duricare.telemetry.mqtt.service.MqttSoilAcquisition;
import ctu.project.duricare.telemetry.mqtt.service.MqttSoilIngestService;
import ctu.project.duricare.telemetry.mqtt.service.MqttSoilPolicy;
import ctu.project.duricare.telemetry.provision.dto.SensorProvisionRequest;
import ctu.project.duricare.telemetry.provision.service.SensorProvisionService;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;
import ctu.project.duricare.telemetry.repository.SensorRepository;
import ctu.project.duricare.telemetry.service.SensorIngestService;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.config.ZoneSourceSettings;
import ctu.project.duricare.telemetry.source.dto.SourceDtos;
import ctu.project.duricare.telemetry.source.exception.ZoneSourceFailure;
import ctu.project.duricare.telemetry.source.repository.SourceAssignmentRepository;
import ctu.project.duricare.telemetry.source.repository.SourceDiscoveryRepository;
import ctu.project.duricare.telemetry.source.repository.SourceNodeRepository;
import ctu.project.duricare.telemetry.source.repository.SourceProviderRepository;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;
import ctu.project.duricare.telemetry.source.repository.SourceStreamRepository;
import ctu.project.duricare.telemetry.source.service.IdempotentReadingWriter;
import ctu.project.duricare.telemetry.source.service.SourceDiscoveryService;
import ctu.project.duricare.telemetry.source.service.SourceRegistryService;
import ctu.project.duricare.telemetry.source.service.SourceRoutingService;
import ctu.project.duricare.telemetry.source.service.ZoneSourceReader;
import ctu.project.duricare.telemetry.source.service.ZoneSourceRoutingCoordinator;
import ctu.project.duricare.telemetry.source.service.ZoneSourceService;
import ctu.project.duricare.testing.IsolatedDatabaseTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/** Full real restricted-role/JPA/JDBC source flow, production transaction proxies and callback. No broker/provider. */
@IsolatedDatabaseTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MqttSoilProtocolIntegrationTest {
    final ZoneSourceProtocolSupport support = new ZoneSourceProtocolSupport();
    final ZoneSourceIntegrationTest f = support.f;
    String namespace = "durian";
    MqttSoilRepository soil;
    MqttSoilPolicy policy;
    MqttSoilCatalog mqttCatalog;
    MqttRoutingValidator mqtt;
    SensorProvisionService provision;
    SourceDiscoveryService discovery;
    SensorRepository sensors;
    SensorReadingRepository readings;
    IdempotentReadingWriter writer;
    MqttMessageListener listener;

    @BeforeAll
    void start() throws Exception {
        f.fixture();
        f.root.execute("SET search_path TO " + f.app + ",pg_catalog; "
                + "SET duricare.mqtt_soil_expansion='EXPLICITLY_APPROVED'; " + f.resource("mqtt-soil-expand.sql"));
        var source = new SourceSchemaCheck(new JdbcTemplate(f.ds), f.factory.getObject());
        soil = new MqttSoilRepository(new JdbcTemplate(f.ds), source);
        var identity = new SourceIdentityProperties(true, false);
        var settings = new ZoneSourceSettings(true);
        f.catalog = org.mockito.Mockito.spy(f.catalog);
        mqttCatalog = org.mockito.Mockito.spy(new MqttSoilCatalog(soil, source));
        policy = new MqttSoilPolicy(new MqttSoilSettings(true), identity, settings, new FarmVisualSettings(true),
                mqttCatalog, soil, f.db, f.catalog);
        policy.afterPropertiesSet();
        configure("durian");
    }

    void configure(String prefix) {
        namespace = prefix;
        var source = new SourceSchemaCheck(new JdbcTemplate(f.ds), f.factory.getObject());
        var identity = new SourceIdentityProperties(true, false);
        var settings = new ZoneSourceSettings(true);
        mqtt = new MqttRoutingValidator(prefix + "/+/sensors", policy);
        var repos = new JpaRepositoryFactory(f.em);
        sensors = repos.getRepository(SensorRepository.class);
        readings = repos.getRepository(SensorReadingRepository.class);
        f.coordinator = new ZoneSourceRoutingCoordinator(settings, f.db, f.users, f.em, mqtt);
        f.registry = f.proxy(new SourceRegistryService(repos.getRepository(SourceProviderRepository.class),
                repos.getRepository(SourceNodeRepository.class), repos.getRepository(SourceStreamRepository.class),
                f.users, source, identity, mqtt, f.clock, soil));
        f.routing = f.proxy(new SourceRoutingService(repos.getRepository(SourceStreamRepository.class),
                repos.getRepository(SourceAssignmentRepository.class), repos.getRepository(SourceProviderRepository.class),
                repos.getRepository(SourceNodeRepository.class), sensors, f.users, repos.getRepository(UserRepository.class),
                source, identity, repos.getRepository(IotLabStreamMappingRepository.class), mqtt, f.clock, f.coordinator));
        f.binding = f.proxy(new IotLabSourceBindingService(identity, source, f.users,
                repos.getRepository(SourceStreamRepository.class), repos.getRepository(SourceNodeRepository.class),
                repos.getRepository(SourceProviderRepository.class), repos.getRepository(SourceAssignmentRepository.class),
                sensors, repos.getRepository(IotLabStreamMappingRepository.class), f.coordinator));
        f.service = new ZoneSourceService(settings, f.db, f.catalog, f.users, identity, new FarmVisualSettings(true),
                f.registry, f.routing, f.binding, f.coordinator);
        f.reader = new ZoneSourceReader(f.db, f.service, f.users, mqtt, new IotLabProperties(), f.clock);
        provision = new SensorProvisionService(soil, policy, f.users, f.manager);
        discovery = new SourceDiscoveryService(new SourceDiscoveryRepository(new JdbcTemplate(f.ds)), f.users,
                new FarmVisualSettings(true), identity, source, mqtt);
        writer = f.proxy(new IdempotentReadingWriter(new JdbcTemplate(f.ds), source, identity, soil));
        var alerts = mock(HardAlertRuleEngine.class);
        var acquired = new MqttSoilAcquisition(policy, repos.getRepository(SourceAssignmentRepository.class), writer,
                readings);
        var legacy = new SensorIngestService(repos.getRepository(ZoneRepository.class), sensors, readings, alerts,
                new MqttIdentityAdapter(identity, repos.getRepository(SourceAssignmentRepository.class), writer, readings,
                        soil));
        listener = new MqttMessageListener(legacy, mqtt, new MqttPayloadDecoder(),
                new MqttSoilIngestService(new MqttSoilSettings(true), sensors, acquired, alerts, f.clock));
    }

    @AfterAll
    void stop() { support.close(); }

    ZoneSourceIntegrationTest.Target target(MqttSoilMetric metric) {
        try (var actor = f.admin()) {
            var original = f.target();
            var sensor = provision.provision(original.code(), metric.type(),
                    new SensorProvisionRequest(metric.unit(), "TEST synthetic Sensor"));
            var target = new ZoneSourceIntegrationTest.Target(original.farm(), original.zone(), sensor.id(),
                    original.code(), original.provider(), 0);
            long stream = stream(target, metric, "SYNTHETIC_TEST");
            return new ZoneSourceIntegrationTest.Target(target.farm(), target.zone(), target.sensor(), target.code(),
                    target.provider(), stream);
        }
    }

    long stream(ZoneSourceIntegrationTest.Target t, MqttSoilMetric metric, String basis) {
        return stream(t, metric.type(), basis);
    }

    long stream(ZoneSourceIntegrationTest.Target t, SensorType type, String basis) {
        var request = new java.util.LinkedHashMap<String, Object>();
        request.putAll(Map.of("contractVersion", "ZS-1", "kind", "REGISTER_STREAM", "operationId",
                UUID.randomUUID().toString(), "providerId", "" + t.provider(), "mqttTopic", topic(t),
                "externalId", "TEST-" + UUID.randomUUID(), "sensorType", type.name(),
                "reason", "TEST synthetic stream", "dataBasis", basis));
        var applied = f.service.command(f.command(request));
        return Long.parseLong((String) ((Map<?, ?>) applied.receipt().get("after")).get("id"));
    }

    String topic(ZoneSourceIntegrationTest.Target t) { return namespace + "/" + t.code() + "/sensors"; }

    Map<String, Object> assign(ZoneSourceIntegrationTest.Target t, long stream) {
        var body = f.assign(t, stream);
        body.put("expectedUnit", "mg/kg");
        body.put("mqttTopic", topic(t));
        return body;
    }

    @Test
    void actualProvisionRegisterAssignCallbackStatusAndDiscoveryAgree() {
        var t = target(MqttSoilMetric.N);
        try (var actor = f.admin()) {
            f.service.command(f.command(assign(t, t.stream())));
            listener.messageArrived(topic(t), new MqttMessage(("{\"zone\":\"" + t.code()
                    + "\",\"soil_n\":0,\"soil_units\":{\"soil_n\":\"mg/kg\"},\"timestamp\":123}")
                    .getBytes(StandardCharsets.UTF_8)));
            assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app
                    + ".sensor_reading WHERE sensor_id=? AND data_basis='SYNTHETIC_TEST' AND identity_version=1",
                    Long.class, t.sensor())).isEqualTo(1);
            var detail = discovery.detail("" + t.stream(), Map.of());
            assertThat(detail.dataBasis()).isEqualTo("SYNTHETIC_TEST");
            assertThat(detail.acquisitionSupport()).isEqualTo("LEGACY_MQTT_COMPATIBLE");
            String status = ctu.project.duricare.telemetry.source.service.ZoneSourceCodecTestAccess.JSON
                    .writeValueAsString(f.reader.status(t.code(), Map.of()));
            assertThat(status).contains("SYNTHETIC_TEST", "RECORDED_RECENTLY");
        }
    }

    @Test
    void fiveMetricCallbackDoesNotRepeatStartupCatalogChecksAndClosedRouteStillRefuses() {
        var t = eightRoutes();
        String payload = "{\"zone\":\"" + t.code()
                + "\",\"soil_ph\":6,\"soil_ec\":100,\"soil_n\":1,\"soil_p\":2,\"soil_k\":3,"
                + "\"soil_units\":{\"soil_ph\":\"NONE\",\"soil_ec\":\"µS/cm\","
                + "\"soil_n\":\"mg/kg\",\"soil_p\":\"mg/kg\",\"soil_k\":\"mg/kg\"}}";
        org.mockito.Mockito.clearInvocations(mqttCatalog, f.catalog);
        deliver(t, payload);
        assertThat(zoneRows(t)).isEqualTo(5);
        org.mockito.Mockito.verifyNoInteractions(mqttCatalog, f.catalog);
        try (var actor = f.admin()) { f.routing.disable(t.stream(), 1); }
        org.mockito.Mockito.clearInvocations(mqttCatalog, f.catalog);
        deliver(t, payload);
        // Other four observations commit, but closing N immediately prevents another N observation.
        assertThat(zoneRows(t)).isEqualTo(9);
        assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app
                + ".sensor_reading WHERE sensor_id=?", Long.class, t.sensor())).isEqualTo(1);
        org.mockito.Mockito.verifyNoInteractions(mqttCatalog, f.catalog);
    }

    @Test
    void retainedRefusedAndDuplicateDeliveriesRemainTwoObservations() {
        var t = target(MqttSoilMetric.N);
        try (var actor = f.admin()) { f.service.command(f.command(assign(t, t.stream()))); }
        var message = new MqttMessage(("{\"zone\":\"" + t.code()
                + "\",\"soil_n\":2,\"soil_units\":{\"soil_n\":\"mg/kg\"}}")
                .getBytes(StandardCharsets.UTF_8));
        message.setRetained(true);
        listener.messageArrived(topic(t), message);
        assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app + ".sensor_reading WHERE sensor_id=?",
                Long.class, t.sensor())).isZero();
        message.setRetained(false);
        listener.messageArrived(topic(t), message);
        listener.messageArrived(topic(t), message);
        assertThat(f.root.queryForObject("SELECT count(DISTINCT receipt_id) FROM " + f.app
                + ".sensor_reading WHERE sensor_id=?", Long.class, t.sensor())).isEqualTo(2);
    }

    @Test
    void newNewAndNewLegacyAssignmentsExcludeSameChannelWithTwoWaitingTransactions() throws Exception {
        for (boolean legacy : List.of(false, true)) {
            var t = target(MqttSoilMetric.N);
            long second;
            try (var actor = f.admin()) { second = stream(t, MqttSoilMetric.N, "SYNTHETIC_TEST"); }
            try (var blocker = f.ds.getConnection()) {
                blocker.setAutoCommit(false);
                blocker.createStatement().execute("SELECT id FROM " + f.app + ".sensor WHERE id=" + t.sensor()
                        + " FOR NO KEY UPDATE");
                var a = CompletableFuture.supplyAsync(() -> attempt(() -> f.service.command(f.command(assign(t,
                        t.stream())))));
                var b = CompletableFuture.supplyAsync(() -> attempt(() -> legacy
                        ? f.routing.assign(second, new SourceDtos.AssignmentRequest(t.sensor(), 0L, "mg/kg", null,
                                topic(t), "TEST legacy assign", false))
                        : f.service.command(f.command(assign(t, second)))));
                long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
                long waiting;
                do {
                    waiting = f.root.queryForObject("SELECT count(*) FROM pg_stat_activity a "
                            + "WHERE a.datname=current_database() AND cardinality(pg_blocking_pids(a.pid))>0 "
                            + "AND a.query LIKE ?", Long.class, "%" + f.app + ".sensor%FOR NO KEY UPDATE%");
                    if (waiting < 2) { Thread.sleep(10); }
                } while (waiting < 2 && System.nanoTime() < until);
                assertThat(waiting).isEqualTo(2);
                blocker.commit();
                var outcomes = List.of(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS));
                assertThat(outcomes.stream().filter("APPLIED"::equals).count()).isEqualTo(1);
                assertThat(outcomes.stream().filter(s -> s.contains("MQTT_CHANNEL_AMBIGUOUS")).count()).isEqualTo(1);
            }
            assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app
                    + ".source_assignment WHERE sensor_id=? AND effective_to IS NULL", Long.class, t.sensor()))
                    .isEqualTo(1);
        }
    }

    @Test
    void MS45_MS52_crossProviderNewLegacyAdmissionSerializesAndRechecks() throws Exception {
        for (boolean legacy : List.of(false, true)) {
            var t = target(MqttSoilMetric.N);
            long provider = new TransactionTemplate(f.manager).execute(tx -> {
                var p = new ctu.project.duricare.telemetry.source.entity.SourceProvider();
                p.setCode("TEST-cross-provider-" + UUID.randomUUID());
                p.setAdapterKind("MQTT"); p.setConfigRef("legacy-mqtt"); p.setCreatedAt(f.clock.instant());
                f.em.persist(p); f.em.flush(); return p.getId();
            });
            var other = new ZoneSourceIntegrationTest.Target(t.farm(), t.zone(), t.sensor(), t.code(), provider, 0);
            long second;
            try (var actor = f.admin()) { second = stream(other, MqttSoilMetric.N, "SYNTHETIC_TEST"); }
            try (var blocker = f.ds.getConnection()) {
                blocker.setAutoCommit(false);
                blocker.createStatement().execute("SELECT id FROM " + f.app + ".sensor WHERE id=" + t.sensor()
                        + " FOR NO KEY UPDATE");
                var a = CompletableFuture.supplyAsync(() -> attempt(() -> f.service.command(f.command(assign(t, t.stream())))));
                var b = CompletableFuture.supplyAsync(() -> attempt(() -> legacy
                        ? f.routing.assign(second, new SourceDtos.AssignmentRequest(t.sensor(), 0L, "mg/kg", null,
                                topic(t), "TEST cross-provider legacy", false))
                        : f.service.command(f.command(assign(t, second)))));
                long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
                long waiting;
                do {
                    waiting = f.root.queryForObject("SELECT count(*) FROM pg_stat_activity a "
                            + "WHERE a.datname=current_database() AND cardinality(pg_blocking_pids(a.pid))>0 "
                            + "AND a.query LIKE ?", Long.class, "%" + f.app + ".sensor%FOR NO KEY UPDATE%");
                    if (waiting < 2) { Thread.sleep(10); }
                } while (waiting < 2 && System.nanoTime() < until);
                assertThat(waiting).isEqualTo(2);
                blocker.commit();
                var outcomes = List.of(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS));
                assertThat(outcomes.stream().filter("APPLIED"::equals).count()).isEqualTo(1);
                assertThat(outcomes.stream().filter(code -> code.equals("SOURCE_MQTT_CHANNEL_AMBIGUOUS")
                        || code.equals("ZS_MQTT_CHANNEL_AMBIGUOUS")).count()).isEqualTo(1);
            }
            assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app
                    + ".source_assignment WHERE sensor_id=? AND effective_to IS NULL", Long.class, t.sensor())).isEqualTo(1);
        }
    }

    @Test
    void MS46_MS52_distinctConfiguredTopicsAndCanonicalBoundIoTLabAllWriteOneSensor() {
        var t = target(MqttSoilMetric.N);
        var firstListener = listener;
        String firstTopic = topic(t);
        try {
            try (var actor = f.admin()) { f.service.command(f.command(assign(t, t.stream()))); }
            // A second runtime has a separately configured, valid literal namespace, not a widened filter.
            configure("durian-backup");
            long otherProvider = new TransactionTemplate(f.manager).execute(tx -> {
                var provider = new ctu.project.duricare.telemetry.source.entity.SourceProvider();
                provider.setCode("TEST-valid-second-provider-" + UUID.randomUUID());
                provider.setAdapterKind("MQTT"); provider.setConfigRef("legacy-mqtt");
                provider.setCreatedAt(f.clock.instant()); f.em.persist(provider); f.em.flush();
                return provider.getId();
            });
            var other = new ZoneSourceIntegrationTest.Target(t.farm(), t.zone(), t.sensor(), t.code(), otherProvider, 0);
            long second;
            try (var actor = f.admin()) {
                second = stream(other, MqttSoilMetric.N, "SYNTHETIC_TEST");
                f.service.command(f.command(assign(t, second)));
            }
            var i = support.unboundIot(t, SensorType.SOIL_N, "mg/kg", 11L);
            var body = assign(t, i.stream());
            body.put("mqttTopic", null); body.put("expectedExternalSensorId", "11");
            body.put("mappingId", "" + i.mapping()); body.put("bindIfUnbound", true);
            body.put("reactivatePolling", true);
            body.put("expectedMappingVersion", "" + f.root.queryForObject("SELECT version FROM " + f.app
                    + ".iotlab_stream_mapping WHERE id=?", Long.class, i.mapping()));
            try (var actor = f.admin()) { f.service.command(f.command(body)); }
            String payload = "{\"zone\":\"" + t.code() + "\",\"soil_n\":7,\"soil_units\":{\"soil_n\":\"mg/kg\"}}";
            firstListener.messageArrived(firstTopic, new MqttMessage(payload.getBytes(StandardCharsets.UTF_8)));
            listener.messageArrived(topic(t), new MqttMessage(payload.getBytes(StandardCharsets.UTF_8)));
            assertThat(f.root.queryForObject("SELECT enabled FROM " + f.app
                    + ".iotlab_stream_mapping WHERE id=?", Boolean.class, i.mapping())).isTrue();
            long version = f.root.queryForObject("SELECT version FROM " + f.app + ".iotlab_stream_mapping WHERE id=?", Long.class, i.mapping());
            Instant now = Instant.now();
            writer.write(new IdempotentReadingWriter.Acquisition(i.stream(), f.assignment(i.stream()), t.sensor(),
                    "IOTLAB", "TEST-multisource-" + UUID.randomUUID(), 9, now, now, now, UUID.randomUUID(),
                    "PROVIDER_RESULT_TIME", "ROUTING_ONLY", "mg/kg", i.mapping(), version));
            assertThat(f.root.queryForObject("SELECT count(DISTINCT source_stream_id) FROM " + f.app
                    + ".sensor_reading WHERE sensor_id=?", Long.class, t.sensor())).isEqualTo(3);
            assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app
                    + ".sensor_reading WHERE sensor_id=? AND identity_version=1 AND observed_unit='mg/kg'",
                    Long.class, t.sensor())).isEqualTo(3);
        } finally { configure("durian"); }
    }

    @Test
    void MS80_writerBeforeAdmissionCommitsUnknownHistoryAndPreventsAdmission() throws Exception {
        var t = target(MqttSoilMetric.N);
        var legacy = f.proxy(new IotLabReadingWriter(readings, soil));
        var sensor = sensors.findById(t.sensor()).orElseThrow();
        support.trace.begin();
        support.trace.holdAfter = sql -> sql.contains(".sensor where id=? for share");
        try {
            var writing = CompletableFuture.runAsync(() -> legacy.insert(sensor, "TEST-before-" + UUID.randomUUID(), 1, Instant.now()));
            assertThat(support.trace.reached.await(2, TimeUnit.SECONDS)).isTrue();
            var admission = CompletableFuture.supplyAsync(() -> attempt(() -> f.service.command(f.command(assign(t, t.stream())))));
            f.awaitDatabaseLock("FOR NO KEY UPDATE");
            support.trace.release.countDown();
            writing.get(10, TimeUnit.SECONDS);
            assertThat(admission.get(10, TimeUnit.SECONDS)).isEqualTo("MS_UNIT_HISTORY_UNVERIFIED");
            assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app
                    + ".source_assignment WHERE sensor_id=?", Long.class, t.sensor())).isZero();
            assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app
                    + ".sensor_reading WHERE sensor_id=? AND identity_version=0", Long.class, t.sensor())).isEqualTo(1);
        } finally { saveTrace("MS80-writer-first"); support.trace.reset(); }
    }

    @Test
    void MS80_admissionBeforeLegacyWriterRefusesUnknownObservationAndKeepsRoute() throws Exception {
        var t = target(MqttSoilMetric.N);
        var legacy = f.proxy(new IotLabReadingWriter(readings, soil));
        var sensor = sensors.findById(t.sensor()).orElseThrow();
        support.trace.begin();
        support.trace.holdAfter = sql -> sql.contains(".sensor where id=? for no key update");
        try {
            var admission = CompletableFuture.supplyAsync(() -> attempt(() -> f.service.command(f.command(assign(t, t.stream())))));
            assertThat(support.trace.reached.await(2, TimeUnit.SECONDS)).isTrue();
            var writing = CompletableFuture.supplyAsync(() -> {
                try { legacy.insert(sensor, "TEST-after-" + UUID.randomUUID(), 1, Instant.now()); return "WRITTEN"; }
                catch (MqttSoilFailure refused) { return refused.getMessage(); }
            });
            f.awaitDatabaseLock("FOR SHARE");
            support.trace.release.countDown();
            assertThat(admission.get(10, TimeUnit.SECONDS)).isEqualTo("APPLIED");
            assertThat(writing.get(10, TimeUnit.SECONDS)).isEqualTo("MS_UNIT_UNVERIFIED");
            assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app
                    + ".source_assignment WHERE sensor_id=? AND effective_to IS NULL", Long.class, t.sensor())).isEqualTo(1);
            assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app
                    + ".sensor_reading WHERE sensor_id=?", Long.class, t.sensor())).isZero();
        } finally { saveTrace("MS80-admission-first"); support.trace.reset(); }
    }

    void saveTrace(String name) throws Exception { support.save(name); }

    String attempt(Supplier<?> work) {
        try (var actor = f.admin()) {
            try { work.get(); return "APPLIED"; }
            catch (ZoneSourceFailure failure) { return failure.code(); }
            catch (MqttSoilFailure failure) { return failure.getMessage(); }
            catch (ctu.project.duricare.telemetry.source.exception.SourceIdentityException failure) {
                return failure.getReason();
            }
        }
    }

    @Test
    void legacyIoTLabWriterCannotPolluteAnOpenChemistryChannelAndCloseKeepsHistory() {
        var t = target(MqttSoilMetric.N);
        try (var actor = f.admin()) { f.service.command(f.command(assign(t, t.stream()))); }
        var sensor = sensors.findById(t.sensor()).orElseThrow();
        var legacy = f.proxy(new IotLabReadingWriter(readings, soil));
        assertThatThrownBy(() -> legacy.insert(sensor, "TEST-no-unit-" + UUID.randomUUID(), 1, Instant.now()))
                .isInstanceOf(MqttSoilFailure.class).hasMessage("MS_UNIT_UNVERIFIED");
        try (var actor = f.admin()) { f.routing.disable(t.stream(), 1); }
        legacy.insert(sensor, "TEST-after-close-" + UUID.randomUUID(), 1, Instant.now());
        assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app
                + ".sensor_reading WHERE sensor_id=? AND identity_version=0", Long.class, t.sensor())).isEqualTo(1);
        try (var actor = f.admin()) {
            var body = assign(t, t.stream());
            body.put("newExpectedVersion", "1");
            body.put("expectedCurrentState", "CLOSED");
            body.put("expectedCurrentAssignmentId", "" + f.root.queryForObject("SELECT id FROM " + f.app
                    + ".source_assignment WHERE source_stream_id=?", Long.class, t.stream()));
            assertThatThrownBy(() -> f.service.command(f.command(body))).hasMessage("MS_UNIT_HISTORY_UNVERIFIED");
        }
    }

    @Test
    void appliedRegistrationReplayIsBoundToOriginalOptionalFieldPresence() {
        var t = target(MqttSoilMetric.N);
        try (var actor = f.admin()) {
            var body = new java.util.LinkedHashMap<String, Object>(Map.of("contractVersion", "ZS-1", "kind",
                    "REGISTER_STREAM", "operationId", UUID.randomUUID().toString(), "providerId", "" + t.provider(),
                    "mqttTopic", topic(t), "externalId", "TEST-" + UUID.randomUUID(), "sensorType", "SOIL_P",
                    "reason", "TEST recovery"));
            var first = f.service.command(f.command(body));
            var replay = f.service.command(f.command(body));
            assertThat(replay.replayed()).isTrue();
            var json = ctu.project.duricare.telemetry.source.service.ZoneSourceCodecTestAccess.JSON;
            assertThat((tools.jackson.databind.JsonNode) json.valueToTree(replay.receipt().get("after")))
                    .isEqualTo(json.valueToTree(first.receipt().get("after")));
            body.put("dataBasis", "UNVERIFIED_TELEMETRY");
            assertThatThrownBy(() -> f.service.command(f.command(body))).hasMessage("ZS_OPERATION_BODY_CONFLICT");
        }
    }

    @Test
    void invalidUnitReturnsConflictWithoutDeletingOrChangingExistingSensor() {
        var t = target(MqttSoilMetric.N);
        try (var actor = f.admin()) {
            var same = provision.provision(t.code(), SensorType.SOIL_N,
                    new SensorProvisionRequest("mg/kg", "TEST repeated reason"));
            assertThat(same.id()).isEqualTo(t.sensor());
            assertThat(same.created()).isFalse();
            assertThatThrownBy(() -> provision.provision(t.code(), SensorType.SOIL_N,
                    new SensorProvisionRequest("ppm", "TEST wrong unit"))).hasMessage("MS_VALIDATION");
        }
        assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app
                + ".sensor WHERE zone_id=? AND type='SOIL_N' AND unit='mg/kg'", Long.class, t.zone())).isEqualTo(1);
    }

    ctu.project.duricare.telemetry.iotlab.service.IotLabMappingService mappingService() {
        var repos = new JpaRepositoryFactory(f.em);
        return new ctu.project.duricare.telemetry.iotlab.service.IotLabMappingService(
                repos.getRepository(IotLabStreamMappingRepository.class), repos.getRepository(ZoneRepository.class),
                sensors, f.users, mock(ctu.project.duricare.telemetry.iotlab.client.IotLabClient.class),
                new ctu.project.duricare.telemetry.iotlab.service.IotLabExecutionGate(), f.manager,
                repos.getRepository(ctu.project.duricare.telemetry.iotlab.repository.IotLabMappingProgressRepository.class),
                new IotLabProperties(), f.clock, repos.getRepository(UserRepository.class),
                mock(ctu.project.duricare.telemetry.iotlab.service.IIotLabRunLogService.class), soil);
    }

    @Test
    void realIoTLabCreatorAndProvisionShareNaturalKeyAcrossReplicas() throws Exception {
        ZoneSourceIntegrationTest.Target t;
        try (var actor = f.admin()) { t = f.target(); }
        var mapping = mappingService();
        long stream = Math.abs(UUID.randomUUID().getMostSignificantBits() % 1000000000L) + 100;
        try (var blocker = f.ds.getConnection()) {
            blocker.setAutoCommit(false);
            try (var st = blocker.createStatement()) {
                st.execute("SELECT pg_advisory_xact_lock(hashtextextended('MS-SENSOR-1:" + t.zone()
                        + ":SOIL_K',0))");
            }
            var a = CompletableFuture.supplyAsync(() -> {
                try (var actor = f.admin()) {
                    return provision.provision(t.code(), SensorType.SOIL_K,
                            new SensorProvisionRequest("mg/kg", "TEST concurrent natural key")).id();
                }
            });
            var b = CompletableFuture.supplyAsync(() -> {
                try (var actor = f.admin()) {
                    mapping.put(new ctu.project.duricare.telemetry.iotlab.service.IotLabMappingService.MappingRequest(
                            null, stream, 23L, t.zone(), SensorType.SOIL_K, 11L, "mg/kg", false));
                    return sensors.findByZoneCodeAndType(t.code(), SensorType.SOIL_K).orElseThrow().getId();
                }
            });
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
            long waits;
            do {
                waits = f.root.queryForObject("SELECT count(*) FROM pg_stat_activity a WHERE "
                        + "a.datname=current_database() AND cardinality(pg_blocking_pids(a.pid))>0 "
                        + "AND a.query LIKE '%pg_advisory_xact_lock%'", Long.class);
                if (waits < 2) { Thread.sleep(10); }
            } while (waits < 2 && System.nanoTime() < end);
            assertThat(waits).isEqualTo(2);
            blocker.commit();
            assertThat(a.get(10, TimeUnit.SECONDS)).isEqualTo(b.get(10, TimeUnit.SECONDS));
        }
        assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app
                + ".sensor WHERE zone_id=? AND type='SOIL_K'", Long.class, t.zone())).isEqualTo(1);
    }

    @Test
    void failedIoTLabMappingRollsBackNewSensorInSameTransaction() {
        try (var actor = f.admin()) {
            var t = f.target();
            var mapping = mappingService();
            long stream = Math.abs(UUID.randomUUID().getMostSignificantBits() % 1000000000L) + 100;
            mapping.put(new ctu.project.duricare.telemetry.iotlab.service.IotLabMappingService.MappingRequest(
                    null, stream, 23L, t.zone(), SensorType.SOIL_N, 11L, "mg/kg", false));
            assertThatThrownBy(() -> mapping.put(
                    new ctu.project.duricare.telemetry.iotlab.service.IotLabMappingService.MappingRequest(
                            null, stream, 23L, t.zone(), SensorType.SOIL_P, 11L, "mg/kg", false)))
                    .hasMessageContaining("Duplicate stream ID");
            assertThat(sensors.findByZoneCodeAndType(t.code(), SensorType.SOIL_P)).isEmpty();
            assertThat(sensors.findByZoneCodeAndType(t.code(), SensorType.SOIL_N)).isPresent();
        }
    }

    @Test
    void disabledAdminIsRevalidatedInActualProvisionTransaction() {
        try (var actor = f.admin()) {
            var t = f.target();
            f.root.update("UPDATE " + f.app + ".app_user SET enabled=false WHERE id=?", f.adminId);
            try {
                assertThatThrownBy(() -> provision.provision(t.code(), SensorType.SOIL_N,
                        new SensorProvisionRequest("mg/kg", "TEST disabled actor")))
                        .isInstanceOf(ctu.project.duricare.identity.exception.ForbiddenException.class);
                assertThat(sensors.findByZoneCodeAndType(t.code(), SensorType.SOIL_N)).isEmpty();
            } finally {
                f.root.update("UPDATE " + f.app + ".app_user SET enabled=true WHERE id=?", f.adminId);
            }
        }
    }

    @Test
    void secondMetricDatabaseFailureKeepsFirstCommitAndStopsFollowingMetrics() {
        var t = target(MqttSoilMetric.N);
        try (var actor = f.admin()) {
            f.service.command(f.command(assign(t, t.stream())));
            for (var m : List.of(MqttSoilMetric.P, MqttSoilMetric.K)) {
                var se = provision.provision(t.code(), m.type(), new SensorProvisionRequest("mg/kg", "TEST partial"));
                long st = stream(t, m, "SYNTHETIC_TEST");
                var body = assign(t, st);
                body.put("sensorId", "" + se.id());
                f.service.command(f.command(body));
            }
        }
        f.root.execute("CREATE FUNCTION " + f.app + ".test_fail_p() RETURNS trigger LANGUAGE plpgsql AS $$"
                + "BEGIN IF NEW.sensor_id IN (SELECT id FROM " + f.app + ".sensor WHERE zone_id=" + t.zone()
                + " AND type='SOIL_P') THEN RAISE EXCEPTION 'TEST_INJECTED_FAILURE'; END IF; RETURN NEW; END$$; "
                + "CREATE TRIGGER test_fail_p BEFORE INSERT ON " + f.app + ".sensor_reading "
                + "FOR EACH ROW EXECUTE FUNCTION " + f.app + ".test_fail_p()");
        try {
            var message = new MqttMessage(("{\"zone\":\"" + t.code()
                    + "\",\"soil_n\":1,\"soil_p\":2,\"soil_k\":3,\"soil_units\":{"
                    + "\"soil_n\":\"mg/kg\",\"soil_p\":\"mg/kg\",\"soil_k\":\"mg/kg\"}}")
                    .getBytes(StandardCharsets.UTF_8));
            listener.messageArrived(topic(t), message);
            assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app + ".sensor_reading r JOIN "
                    + f.app + ".sensor s ON s.id=r.sensor_id WHERE s.zone_id=? AND s.type='SOIL_N'",
                    Long.class, t.zone())).isEqualTo(1);
            assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app + ".sensor_reading r JOIN "
                    + f.app + ".sensor s ON s.id=r.sensor_id WHERE s.zone_id=? AND s.type IN ('SOIL_P','SOIL_K')",
                    Long.class, t.zone())).isZero();
            listener.messageArrived(topic(t), message);
            assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app + ".sensor_reading r JOIN "
                    + f.app + ".sensor s ON s.id=r.sensor_id WHERE s.zone_id=? AND s.type='SOIL_N'",
                    Long.class, t.zone())).isEqualTo(2);
        } finally {
            f.root.execute("DROP TRIGGER test_fail_p ON " + f.app + ".sensor_reading; DROP FUNCTION "
                    + f.app + ".test_fail_p()");
        }
    }

    ZoneSourceIntegrationTest.Target eightRoutes() {
        var t = target(MqttSoilMetric.N);
        try (var actor = f.admin()) {
            f.root.update("INSERT INTO " + f.app + ".sensor(zone_id,type,unit) VALUES(?, 'HUMIDITY','%'),"
                    + "(?, 'SOIL_MOISTURE','%')", t.zone(), t.zone());
            for (var metric : MqttSoilMetric.values()) {
                provision.provision(t.code(), metric.type(), new SensorProvisionRequest(metric.unit(), "TEST eight"));
            }
            var types = List.of(SensorType.TEMPERATURE, SensorType.HUMIDITY, SensorType.SOIL_MOISTURE,
                    SensorType.SOIL_PH, SensorType.SOIL_EC, SensorType.SOIL_N, SensorType.SOIL_P, SensorType.SOIL_K);
            for (var type : types) {
                var se = sensors.findByZoneCodeAndType(t.code(), type).orElseThrow();
                long st = type == SensorType.SOIL_N ? t.stream() : stream(t, type, "SYNTHETIC_TEST");
                var body = assign(t, st);
                body.put("sensorId", "" + se.getId());
                body.put("expectedUnit", se.getUnit());
                f.service.command(f.command(body));
            }
        }
        return t;
    }

    long zoneRows(ZoneSourceIntegrationTest.Target t) {
        return f.root.queryForObject("SELECT count(*) FROM " + f.app + ".sensor_reading r JOIN " + f.app
                + ".sensor s ON s.id=r.sensor_id WHERE s.zone_id=?", Long.class, t.zone());
    }

    void deliver(ZoneSourceIntegrationTest.Target t, String body) {
        listener.messageArrived(topic(t), new MqttMessage(body.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void allEightApprovedMetricsArePersistedWithAdminDeclaredSyntheticBasis() throws Exception {
        var t = eightRoutes();
        var json = ctu.project.duricare.telemetry.source.service.ZoneSourceCodecTestAccess.JSON;
        var fixture = json.readTree(getClass().getResourceAsStream("/mqtt-soil-fixtures.json")).get("fullPayload");
        String body = fixture.toString().replace(fixture.get("zone").asString(), t.code());
        body = body.substring(0, body.length() - 1) + ",\"simulated\":false,\"dataBasis\":\"UNVERIFIED_TELEMETRY\"}";
        deliver(t, body);
        assertThat(zoneRows(t)).isEqualTo(8);
        assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app + ".sensor_reading r JOIN " + f.app
                + ".sensor s ON s.id=r.sensor_id WHERE s.zone_id=? AND r.identity_version=1 "
                + "AND r.source IS NULL AND r.data_basis='SYNTHETIC_TEST' AND r.observed_unit=s.unit "
                + "AND r.time_basis='SERVER_RECEIVED_TIME' AND r.identity_assurance='ROUTING_ONLY'",
                Long.class, t.zone())).isEqualTo(8);
        for (var type : List.of(SensorType.SOIL_PH, SensorType.SOIL_EC, SensorType.SOIL_N,
                SensorType.SOIL_P, SensorType.SOIL_K)) {
            var metric = MqttSoilMetric.forType(type).orElseThrow();
            assertThat(f.root.queryForObject("SELECT r.value FROM " + f.app + ".sensor_reading r JOIN " + f.app
                    + ".sensor s ON s.id=r.sensor_id WHERE s.zone_id=? AND s.type=?", Double.class, t.zone(),
                    type.name())).isEqualTo(fixture.get(metric.field()).doubleValue());
        }
    }

    @Test
    void allFiveZeroesPersistAndNullMissingAndWrongUnitsNeverBecomeZero() {
        var t = eightRoutes();
        for (var metric : MqttSoilMetric.values()) {
            deliver(t, "{\"zone\":\"" + t.code() + "\",\"" + metric.field() + "\":0,\"soil_units\":{\""
                    + metric.field() + "\":\"" + metric.unit() + "\"}}");
        }
        assertThat(zoneRows(t)).isEqualTo(5);
        assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app + ".sensor_reading r JOIN " + f.app
                + ".sensor s ON s.id=r.sensor_id WHERE s.zone_id=? AND r.value=0", Long.class, t.zone()))
                .isEqualTo(5);
        for (String tail : List.of("", ",\"soil_n\":null", ",\"soil_n\":3", ",\"soil_n\":true",
                ",\"soil_n\":\"0\"", ",\"soil_ec\":1,\"soil_units\":{\"soil_ec\":\"mS/cm\"}")) {
            deliver(t, "{\"zone\":\"" + t.code() + "\"" + tail + "}");
        }
        assertThat(zoneRows(t)).isEqualTo(5);
    }

    @Test
    void invalidSiblingAndWrongUnitEnvelopePreserveValidLegacyAndChemistryOnly() {
        var t = eightRoutes();
        deliver(t, "{\"zone\":\"" + t.code() + "\",\"temperature\":26,\"soil_ph\":\"7\","
                + "\"soil_ec\":42,\"soil_units\":{\"soil_ec\":\"µS/cm\"}}");
        assertThat(zoneRows(t)).isEqualTo(2);
        deliver(t, "{\"zone\":\"" + t.code() + "\",\"temperature\":27,\"soil_n\":1,"
                + "\"soil_p\":2,\"soil_units\":[]}");
        assertThat(zoneRows(t)).isEqualTo(3);
        deliver(t, "{\"zone\":\"" + t.code() + "\",\"temperature\":{},\"soil_n\":1,"
                + "\"soil_units\":{\"soil_n\":\"mg/kg\"}}");
        assertThat(zoneRows(t)).isEqualTo(3);
        deliver(t, "{\"zone\":\"" + t.code() + "\",\"soil_ph\":15,\"soil_n\":-1,"
                + "\"soil_units\":{\"soil_ph\":\"NONE\",\"soil_n\":\"mg/kg\"}}");
        assertThat(zoneRows(t)).isEqualTo(5);
        assertThat(f.root.queryForObject("SELECT r.value FROM " + f.app + ".sensor_reading r JOIN " + f.app
                + ".sensor s ON s.id=r.sensor_id WHERE s.zone_id=? AND s.type='SOIL_PH'", Double.class, t.zone()))
                .isEqualTo(15);
    }
}
