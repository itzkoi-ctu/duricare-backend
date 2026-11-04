package ctu.project.DuriCare.device.iotlab;

import ctu.project.DuriCare.device.alert.HardAlertRuleEngine;
import ctu.project.DuriCare.device.entity.*;
import ctu.project.DuriCare.device.enums.SensorType;
import ctu.project.DuriCare.device.mqtt.*;
import ctu.project.DuriCare.device.repository.*;
import ctu.project.DuriCare.device.service.SensorIngestService;
import ctu.project.DuriCare.testing.*;
import jakarta.persistence.*;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.junit.jupiter.api.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * JPA only, guarded disposable DB; no Boot, polling, broker, migrations, AI or notifications.
 * Writer calls share the fixture transaction here; per-insert REQUIRES_NEW races are not tested.
 */
@IsolatedDatabaseTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class IotLabRoutingRepositoryIntegrationTest {
    final String schema = "test_iot003_" + UUID.randomUUID().toString().replace("-", "");
    final Instant at = Instant.parse("2026-10-11T12:00:00Z");
    LocalContainerEntityManagerFactoryBean factory;
    EntityManager em;
    SensorReadingRepository readings;
    SensorRepository sensors;
    ZoneRepository zones;
    IotLabStreamMappingRepository mappings;
    final List<Zone> destinations = new ArrayList<>();
    final List<IotLabStreamMapping> configured = new ArrayList<>();

    @BeforeAll
    void startJpaInGuardedDisposableDatabase() throws Exception {
        TestDatabaseGuard.validateConfigured();
        try (var db = TestDatabaseGuard.connection(); var statement = db.createStatement()) {
            statement.execute("CREATE SCHEMA " + schema);
        }
        factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"),
                System.getenv("IOTLAB_TEST_DB_USERNAME"), System.getenv("IOTLAB_TEST_DB_PASSWORD")));
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setPackagesToScan("ctu.project.DuriCare.device.entity", "ctu.project.DuriCare.device.iotlab");
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create", "hibernate.default_schema", schema,
                "hibernate.physical_naming_strategy", "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy"));
        factory.afterPropertiesSet();
    }

    @BeforeEach
    void syntheticTwoFarmFixture() {
        em = Objects.requireNonNull(factory.getObject()).createEntityManager();
        em.getTransaction().begin();
        var repositories = new JpaRepositoryFactory(em);
        readings = repositories.getRepository(SensorReadingRepository.class);
        sensors = repositories.getRepository(SensorRepository.class);
        zones = repositories.getRepository(ZoneRepository.class);
        mappings = repositories.getRepository(IotLabStreamMappingRepository.class);
        destinations.clear();
        configured.clear();
        for (int n = 1; n <= 2; n++) {
            var farm = Farm.builder().name("TEST-IOT003-farm-" + n).build();
            em.persist(farm);
            var zone = Zone.builder().code("TEST-IOT003-zone-" + n).farm(farm).build();
            em.persist(zone);
            destinations.add(zone);
            for (var type : List.of(SensorType.TEMPERATURE, SensorType.HUMIDITY, SensorType.SOIL_MOISTURE)) {
                var sensor = new Sensor();
                sensor.setZone(zone);
                sensor.setType(type);
                em.persist(sensor);
                if (type == SensorType.SOIL_MOISTURE) continue;
                var m = new IotLabStreamMapping();
                m.setStationId(n * 1001L);
                m.setStreamId(n * 1100L + type.ordinal() + 1);
                m.setExpectedSensorId(7000 + m.getStreamId());
                m.setExpectedUnit(type == SensorType.TEMPERATURE ? "C" : "%");
                m.setZone(zone);
                m.setSensorType(type);
                m.setEnabled(true);
                em.persist(m);
                configured.add(m);
            }
        }
        em.flush();
    }

    IotLabIngestService ingest() {
        return new IotLabIngestService(readings, sensors, new IotLabReadingWriter(readings));
    }

    IotLabClient.Observation observation(IotLabStreamMapping m) {
        return new IotLabClient.Observation(m.getStreamId().toString(), "TEST-" + m.getStreamId(),
                "25 " + m.getExpectedUnit(), at.toString());
    }

    List<String> snapshot() {
        return em.createQuery("select r from SensorReading r order by r.id", SensorReading.class).getResultList().stream()
                .map(r -> r.getId() + ":" + r.getSensor().getId() + ":" + r.getSensor().getZone().getId()
                        + ":" + r.getValue() + ":" + r.getRecordAt() + ":" + r.getSource() + ":" + r.getExternalId()).toList();
    }

    @Test
    void persistedTwoStationMappingsRouteFourStreamsAndReplayPreservesExactHistoricalRows() {
        var service = ingest();
        assertThat(mappings.findByEnabledTrueOrderByStreamIdAsc()).hasSize(4);
        for (var m : configured) {
            assertThat(service.ingest(m, List.of(observation(m))).stats().inserted).isEqualTo(1);
            m.setLastResultTime(at);
            mappings.saveAndFlush(m);
            var row = readings.findBySourceAndExternalId("IOTLAB", "TEST-" + m.getStreamId()).orElseThrow();
            assertThat(row.getSensor().getZone().getId()).isEqualTo(m.getZone().getId());
            assertThat(row.getSensor().getType()).isEqualTo(m.getSensorType());
        }
        em.flush();
        var before = snapshot();
        em.clear();
        for (var m : mappings.findByEnabledTrueOrderByStreamIdAsc()) {
            assertThat(m.getLastResultTime()).isEqualTo(at);
            assertThat(service.ingest(m, List.of(observation(m))).stats().duplicates).isEqualTo(1);
        }
        assertThat(snapshot()).isEqualTo(before);
        for (var zone : destinations) {
            assertThat(readings.findLatestReadingsForFarm(zone.getFarm().getId())).hasSize(2)
                    .allSatisfy(r -> assertThat(r.getSensor().getZone().getId()).isEqualTo(zone.getId()));
        }
        var disabled = mappings.findByEnabledTrueOrderByStreamIdAsc().get(0);
        disabled.setEnabled(false);
        mappings.saveAndFlush(disabled);
        em.clear();
        assertThat(mappings.findByEnabledTrueOrderByStreamIdAsc()).hasSize(3);
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void postgresRejectsConflictingDestinationForAnAlreadyConfiguredStream() {
        var existing = configured.get(0);
        var conflict = new IotLabStreamMapping();
        conflict.setStreamId(existing.getStreamId());
        conflict.setStationId(9999L);
        conflict.setZone(destinations.get(1));
        conflict.setSensorType(existing.getSensorType());
        conflict.setExpectedSensorId(9999L);
        conflict.setEnabled(true);
        assertThatThrownBy(() -> {
            em.persist(conflict);
            em.flush();
        })
                .hasRootCauseInstanceOf(org.postgresql.util.PSQLException.class)
                .satisfies(error -> assertThat(sqlState(error)).isEqualTo("23505"));
    }

    @Test
    void postgresGlobalExternalIdConstraintPreventsOverwriteIntoAnotherFarm() {
        var a = sensors.findByZoneCodeAndType(destinations.get(0).getCode(), SensorType.TEMPERATURE).orElseThrow();
        var b = sensors.findByZoneCodeAndType(destinations.get(1).getCode(), SensorType.TEMPERATURE).orElseThrow();
        var writer = new IotLabReadingWriter(readings);
        writer.insert(a, "TEST-global-id", 25, at);
        assertThatThrownBy(() -> writer.insert(b, "TEST-global-id", 35, at.plusSeconds(1)))
                .hasRootCauseInstanceOf(org.postgresql.util.PSQLException.class)
                .satisfies(error -> assertThat(sqlState(error)).isEqualTo("23505"));
        // Constraint aborts this fixture transaction; its cleanup rolls back both synthetic writes.
    }

    @Test
    void realMqttIngestionKeepsTwoFarmsSeparateAndRejectsCrossZoneInjectionBeforeWrites() {
        var alerts = mock(HardAlertRuleEngine.class);
        var listener = new MqttMessageListener(new SensorIngestService(zones, sensors, readings, alerts),
                new MqttRoutingValidator("durian/+/sensors"));
        for (var zone : destinations)
            listener.messageArrived("durian/" + zone.getCode() + "/sensors", body(zone.getCode()));
        em.flush();
        var before = snapshot();
        assertThat(before).hasSize(6);
        for (var zone : destinations) {
            assertThat(readings.findLatestReadingsForFarm(zone.getFarm().getId())).hasSize(3).allSatisfy(r -> {
                assertThat(r.getSensor().getZone().getId()).isEqualTo(zone.getId());
                assertThat(r.getSource()).isNull();
                assertThat(r.getExternalId()).isNull();
                verify(alerts).check(same(r.getSensor()), same(r));
            });
        }
        clearInvocations(alerts);
        listener.messageArrived("durian/" + destinations.get(0).getCode() + "/sensors", body(destinations.get(1).getCode()));
        listener.messageArrived("durian/TEST-IOT003-missing/sensors", body("TEST-IOT003-missing"));
        em.flush();
        assertThat(snapshot()).isEqualTo(before);
        verifyNoInteractions(alerts);
        assertThat(zones.count()).isEqualTo(2);
        assertThat(sensors.count()).isEqualTo(6);
    }

    @Test
    void mixedSourcesRetainLatestTieOrderingConsecutiveHistoryAndHourlyAveragesWithinFarm() {
        var a = sensors.findByZoneCodeAndType(destinations.get(0).getCode(), SensorType.SOIL_MOISTURE).orElseThrow();
        var b = sensors.findByZoneCodeAndType(destinations.get(1).getCode(), SensorType.SOIL_MOISTURE).orElseThrow();
        var iot = reading(a, "IOTLAB", "TEST-iot-mixed", 20, at);
        var mqtt = reading(a, null, null, 40, at); // Same logical sensor; later ID wins timestamp tie.
        reading(b, "IOTLAB", "TEST-foreign-farm", 90, at);
        em.flush();
        assertThat(readings.findLatestForZoneTypes(a.getZone().getCode(), List.of(SensorType.SOIL_MOISTURE)))
                .extracting(SensorReading::getId).containsExactly(mqtt.getId());
        assertThat(readings.findHistoryForZoneTypes(a.getZone().getCode(), List.of(SensorType.SOIL_MOISTURE), at, at))
                .extracting(SensorReading::getId).containsExactly(iot.getId(), mqtt.getId());
        assertThat(readings.findRecentForSensor(a.getId(), PageRequest.of(0, 2)))
                .extracting(SensorReading::getId).containsExactly(mqtt.getId(), iot.getId());
        var average = readings.findSoilMoistureHourlyAveragesForFarm(a.getZone().getFarm().getId(), at.minusSeconds(1));
        assertThat(average).hasSize(1);
        assertThat(average.get(0).getV()).isEqualTo(30.0);
        assertThat(average.get(0).getZoneId()).isEqualTo(a.getZone().getId());
    }

    SensorReading reading(Sensor sensor, String source, String id, double value, Instant time) {
        var row = new SensorReading();
        row.setSensor(sensor);
        row.setSource(source);
        row.setExternalId(id);
        row.setValue(value);
        row.setRecordAt(time);
        em.persist(row);
        return row;
    }

    MqttMessage body(String zone) {
        return new MqttMessage(("{\"zone\":\"" + zone + "\",\"temperature\":25,\"humidity\":60,\"soil_moisture\":40,\"timestamp\":123456}")
                .getBytes(StandardCharsets.UTF_8));
    }

    String sqlState(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause())
            if (cause instanceof java.sql.SQLException sql) return sql.getSQLState();
        return null;
    }

    @AfterEach
    void rollbackFixtures() {
        if (em != null && em.isOpen()) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            em.close();
        }
    }

    @AfterAll
    void dropOnlyThisTasksSchema() throws Exception {
        if (factory != null && factory.getObject() != null) factory.destroy();
        if (!schema.matches("test_iot003_[a-f0-9]{32}")) throw new IllegalStateException("Unsafe fixture schema");
        try (var db = TestDatabaseGuard.connection(); var statement = db.createStatement()) {
            statement.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        }
    }
}
