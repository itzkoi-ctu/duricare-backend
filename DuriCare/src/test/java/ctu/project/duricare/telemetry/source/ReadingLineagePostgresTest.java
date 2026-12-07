package ctu.project.duricare.telemetry.source;

import java.sql.DriverManager;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;

import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.entity.Tree;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.entity.SourceAssignment;
import ctu.project.duricare.telemetry.source.entity.SourceProvider;
import ctu.project.duricare.telemetry.source.entity.SourceStream;
import ctu.project.duricare.telemetry.source.repository.ReadingLineageRepository;
import ctu.project.duricare.telemetry.source.service.ReadingLineageService;

import static org.assertj.core.api.Assertions.assertThat;

/** Actual Spring Data JPQL/Hibernate/PostgreSQL; no application startup, broker, or production schema. */
@EnabledIfEnvironmentVariable(named = "IOTLAB_TEST_DB_URL", matches = ".+")
class ReadingLineagePostgresTest {
    private static String url;
    private static String user;
    private static String password;
    private static String schema;
    private static SessionFactory factory;
    private static StandardServiceRegistry registry;
    private Session session;
    private ReadingLineageRepository repository;
    private Farm farm;
    private Zone zone;
    private Sensor sensor;
    private SourceProvider provider;
    private SourceStream stream;
    private SourceAssignment assignment;
    private SensorReading reading;

    @BeforeAll
    static void openFixture() throws Exception {
        url = System.getenv("IOTLAB_TEST_DB_URL");
        if (!url.matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/test_mqtt_lineage")) {
            throw new IllegalStateException("Dedicated loopback test database required");
        }
        user = System.getenv("IOTLAB_TEST_DB_USER");
        password = System.getenv("IOTLAB_TEST_DB_PASSWORD");
        schema = "test_lineage_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = DriverManager.getConnection(url, user, password);
                var statement = connection.createStatement()) {
            statement.execute("create schema " + schema);
        }
        registry = new StandardServiceRegistryBuilder().applySetting("hibernate.connection.url", url)
                .applySetting("hibernate.connection.username", user)
                .applySetting("hibernate.connection.password", password)
                .applySetting("hibernate.default_schema", schema).applySetting("hibernate.hbm2ddl.auto", "create-drop")
                .applySetting("hibernate.show_sql", false).applySetting("hibernate.generate_statistics", true).build();
        factory = new MetadataSources(registry).addAnnotatedClass(Farm.class).addAnnotatedClass(Zone.class)
                .addAnnotatedClass(Tree.class).addAnnotatedClass(Sensor.class).addAnnotatedClass(SensorReading.class)
                .addAnnotatedClass(SourceProvider.class).addAnnotatedClass(SourceStream.class)
                .addAnnotatedClass(SourceAssignment.class).buildMetadata().buildSessionFactory();
    }

    @AfterAll
    static void closeFixture() throws Exception {
        if (factory != null) {
            factory.close();
        }
        if (registry != null) {
            StandardServiceRegistryBuilder.destroy(registry);
        }
        if (schema != null) {
            try (var connection = DriverManager.getConnection(url, user, password);
                    var statement = connection.createStatement()) {
                statement.execute("drop schema if exists " + schema + " cascade");
            }
        }
    }

    @BeforeEach
    void seed() {
        session = factory.openSession();
        session.beginTransaction();
        repository = new JpaRepositoryFactory(session).getRepository(ReadingLineageRepository.class);
        farm = Farm.builder().name("TEST-LINEAGE").build();
        session.persist(farm);
        zone = Zone.builder().code("TEST-" + UUID.randomUUID()).farm(farm).build();
        session.persist(zone);
        sensor = new Sensor();
        sensor.setZone(zone);
        sensor.setType(SensorType.SOIL_PH);
        sensor.setUnit("NONE");
        session.persist(sensor);
        provider = new SourceProvider();
        provider.setCode("TEST-PROVIDER");
        provider.setDisplayName("Public provider");
        provider.setAdapterKind("MQTT");
        provider.setConfigRef("PRIVATE-CONFIG-DO-NOT-PROJECT");
        provider.setCreatedAt(Instant.EPOCH);
        session.persist(provider);
        stream = newStream();
        assignment = newAssignment(stream);
        reading = new SensorReading();
        reading.setSensor(sensor);
        reading.setValue(6.2);
        reading.setRecordAt(Instant.EPOCH);
        reading.setSourceStreamId(stream.getId());
        reading.setSourceAssignmentId(assignment.getId());
        session.persist(reading);
        session.flush();
    }

    @AfterEach
    void rollback() {
        if (session != null) {
            session.getTransaction().rollback();
            session.close();
        }
    }

    @Test
    void closedRetiredAssignmentStillLabelsExactHistoricalReadingAfterReplacement() {
        assignment.setEffectiveTo(Instant.EPOCH.plusSeconds(1));
        provider.setRetiredAt(Instant.EPOCH.plusSeconds(2));
        stream.setRetiredAt(Instant.EPOCH.plusSeconds(2));
        var replacement = newStream();
        newAssignment(replacement);
        session.flush();
        factory.getStatistics().clear();
        var found = repository.findPublicLabels(List.of(reading.getId()));
        assertThat(found).hasSize(1);
        assertThat(found.get(0).streamId()).isEqualTo(stream.getId()).isNotEqualTo(replacement.getId());
        assertThat(found.get(0).assignmentId()).isEqualTo(assignment.getId());
        assertThat(found.get(0).publicProviderLabel()).isEqualTo("Public provider");
        assertThat(found.get(0).publicStreamLabel()).isEqualTo("SOIL_PH #" + stream.getId());
        assertThat(factory.getStatistics().getPrepareStatementCount()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"farm", "zone", "sensor", "assignmentType", "streamType", "streamIdentity"})
    void inconsistentIdentityNeverReceivesPublicLabels(String mismatch) {
        switch (mismatch) {
            case "farm" -> assignment.setFarmId(farm.getId() + 9000);
            case "zone" -> assignment.setZoneId(zone.getId() + 9000);
            case "sensor" -> assignment.setSensorId(sensor.getId() + 9000);
            case "assignmentType" -> assignment.setSensorType(SensorType.SOIL_K);
            case "streamType" -> stream.setSensorType(SensorType.SOIL_K);
            case "streamIdentity" -> reading.setSourceStreamId(newStream().getId());
            default -> throw new IllegalArgumentException();
        }
        session.flush();
        assertThat(repository.findPublicLabels(List.of(reading.getId()))).isEmpty();
    }

    @Test
    void legacyNullIdentityAndUnrequestedReadingAreNotInferredBySensorOrTime() {
        var legacy = new SensorReading();
        legacy.setSensor(sensor);
        legacy.setValue(6.2);
        legacy.setRecordAt(Instant.EPOCH);
        session.persist(legacy);
        session.flush();
        assertThat(repository.findPublicLabels(List.of(legacy.getId()))).isEmpty();
        assertThat(repository.findPublicLabels(List.of(reading.getId()))).extracting(row -> row.readingId())
                .containsExactly(reading.getId());
    }

    @Test
    void providerCodeFallbackAndServiceLookupUseRealQueryWithoutPrivateFields() {
        provider.setDisplayName(null);
        session.flush();
        var service = new ReadingLineageService(new SourceIdentityProperties(true, false), repository);
        var found = service.labels(List.of(reading));
        assertThat(found.get(reading.getId()).publicProviderLabel()).isEqualTo("TEST-PROVIDER");
        var json = new tools.jackson.databind.ObjectMapper().writeValueAsString(found);
        assertThat(json).doesNotContain("PRIVATE", "configRef", "externalNamespace", "externalId", "mqttTopic",
                "reason");
    }

    private SourceStream newStream() {
        var s = new SourceStream();
        s.setProviderId(provider.getId());
        s.setSensorType(SensorType.SOIL_PH);
        s.setExternalNamespace("PRIVATE-TOPIC");
        s.setExternalId("PRIVATE-EXTERNAL-ID");
        s.setCreatedAt(Instant.EPOCH);
        session.persist(s);
        return s;
    }

    private SourceAssignment newAssignment(SourceStream s) {
        var a = new SourceAssignment();
        a.setSourceStreamId(s.getId());
        a.setSensorId(sensor.getId());
        a.setFarmId(farm.getId());
        a.setZoneId(zone.getId());
        a.setSensorType(SensorType.SOIL_PH);
        a.setVersion(1L);
        a.setEffectiveFrom(Instant.EPOCH);
        a.setCreatedBy(999L);
        a.setReason("PRIVATE-REASON");
        session.persist(a);
        return a;
    }
}
