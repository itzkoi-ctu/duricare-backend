package ctu.project.duricare.telemetry.source;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;

import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.farm.service.FarmZoneScopeLookupAdapter;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.platform.config.ApiHistoryLimits;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;
import ctu.project.duricare.telemetry.source.entity.SourceProvider;
import ctu.project.duricare.telemetry.source.entity.SourceStream;
import ctu.project.duricare.telemetry.source.repository.SourceAssignmentRepository;
import ctu.project.duricare.telemetry.source.repository.SourceStreamRepository;
import ctu.project.duricare.telemetry.source.service.SourceReadingQueryService;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Actual PostgreSQL HQL, database caps, exact-zone evidence and source filtering. No Boot/network services.
 */
@IsolatedDatabaseTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SourceQueryJpaTest {
    final String schema = "test_iot004_jpa_" + UUID.randomUUID().toString().replace("-", "");
    LocalContainerEntityManagerFactoryBean factory;
    EntityManager em;
    SensorReadingRepository readings;
    SourceStreamRepository streams;
    SourceAssignmentRepository assignments;
    ZoneRepository zones;
    SourceReadingQueryService service;
    CurrentUserContext users;
    Sensor own, other;
    SourceStream a, b;
    Long farmId;
    Instant at = Instant.parse("2026-10-01T00:00:00Z");

    @BeforeAll
    void start() throws Exception {
        TestDatabaseGuard.validateConfigured();
        try (var db = TestDatabaseGuard.connection(); var st = db.createStatement()) {
            st.execute("CREATE SCHEMA " + schema);
        }
        factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"),
                System.getenv("IOTLAB_TEST_DB_USERNAME"), System.getenv("IOTLAB_TEST_DB_PASSWORD")));
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setPackagesToScan("ctu.project.duricare.alerting.entity", "ctu.project.duricare.care.entity",
                "ctu.project.duricare.farm.entity", "ctu.project.duricare.identity.controller",
                "ctu.project.duricare.identity.dto", "ctu.project.duricare.identity.entity",
                "ctu.project.duricare.identity.exception", "ctu.project.duricare.identity.repository",
                "ctu.project.duricare.identity.security", "ctu.project.duricare.identity.service",
                "ctu.project.duricare.telemetry.entity", "ctu.project.duricare.telemetry.source.config",
                "ctu.project.duricare.telemetry.source.controller", "ctu.project.duricare.telemetry.source.dto",
                "ctu.project.duricare.telemetry.source.entity", "ctu.project.duricare.telemetry.source.exception",
                "ctu.project.duricare.telemetry.source.repository", "ctu.project.duricare.telemetry.source.service");
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create", "hibernate.default_schema", schema,
                "hibernate.physical_naming_strategy",
                "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy"));
        factory.afterPropertiesSet();
    }

    @BeforeEach
    void fixture() {
        em = Objects.requireNonNull(factory.getObject()).createEntityManager();
        em.getTransaction().begin();
        var repo = new JpaRepositoryFactory(em);
        readings = repo.getRepository(SensorReadingRepository.class);
        streams = repo.getRepository(SourceStreamRepository.class);
        assignments = repo.getRepository(SourceAssignmentRepository.class);
        zones = repo.getRepository(ZoneRepository.class);
        users = new CurrentUserContext(new FarmZoneScopeLookupAdapter(zones));
        var farm = Farm.builder().name("TEST-own").build();
        em.persist(farm);
        farmId = farm.getId();
        own = sensor("TEST-own", farm);
        var foreign = Farm.builder().name("TEST-foreign").build();
        em.persist(foreign);
        other = sensor("TEST-other", foreign);
        a = stream("TEST-A");
        b = stream("TEST-B");
        em.flush();
        service = new SourceReadingQueryService(readings, streams, assignments, zones, users,
                new ApiHistoryLimits(30, 2, 2, 2));
    }

    Sensor sensor(String code, Farm farm) {
        var z = Zone.builder().code(code).farm(farm).build();
        em.persist(z);
        var s = new Sensor();
        s.setZone(z);
        s.setType(SensorType.TEMPERATURE);
        em.persist(s);
        return s;
    }

    SourceStream stream(String code) {
        var p = new SourceProvider();
        p.setCode(code);
        p.setAdapterKind("MQTT");
        p.setConfigRef("TEST");
        p.setCreatedAt(at);
        em.persist(p);
        var s = new SourceStream();
        s.setProviderId(p.getId());
        s.setExternalNamespace("TOPIC:durian/TEST-own/sensors");
        s.setExternalId("TEMPERATURE");
        s.setSensorType(SensorType.TEMPERATURE);
        s.setCreatedAt(at);
        em.persist(s);
        return s;
    }

    SensorReading row(Sensor sensor, SourceStream stream, Instant time, double value) {
        var r = new SensorReading();
        r.setSensor(sensor);
        r.setValue(value);
        r.setRecordAt(time);
        if (stream != null) {
            r.setSourceStreamId(stream.getId());
            r.setSource("IOTLAB");
        }
        em.persist(r);
        em.flush();
        return r;
    }

    CurrentUserContext.Scope owner() {
        return users.withIdentity(new CurrentUserContext.Identity("TEST@example.invalid", Role.OWNER, farmId, false));
    }

    @Test
    void rawSharedAndSourceHistoryKeepOrderingTiesAndDoNotCrossZones() {
        var first = row(own, a, at, 20);
        var second = row(own, b, at, 40);
        row(other, a, at.plusSeconds(1), 99);
        try (var scope = owner()) {
            assertThat(service.history("TEST-own", SensorType.TEMPERATURE, null, null, null))
                    .extracting(SourceReadingQueryService.Reading::id).containsExactly(first.getId(), second.getId());
            assertThat(service.history("TEST-own", SensorType.TEMPERATURE, a.getId(), null, null))
                    .extracting(SourceReadingQueryService.Reading::id).containsExactly(first.getId());
            assertThat(service.latest("TEST-own", SensorType.TEMPERATURE, null).id()).isEqualTo(second.getId());
            assertThat(service.latest("TEST-own", SensorType.TEMPERATURE, a.getId()).provenance().providerId())
                    .isEqualTo(a.getProviderId());
        }
    }

    @Test
    void sourceHistoryCapUsesSentinelAndInclusiveBounds() {
        row(own, a, at, 20);
        row(own, a, at.plusSeconds(1), 30);
        row(own, a, at.plusSeconds(2), 40);
        try (var scope = owner()) {
            assertThatThrownBy(() -> service.history("TEST-own", SensorType.TEMPERATURE, a.getId(), null, null))
                    .hasMessageContaining("SOURCE_HISTORY_OVERFLOW");
            assertThat(service.history("TEST-own", SensorType.TEMPERATURE, a.getId(), at, at.plusSeconds(1)))
                    .hasSize(2);
            assertThat(service.history("TEST-own", SensorType.TEMPERATURE, a.getId(), at.plusSeconds(1), null))
                    .hasSize(2);
            assertThat(service.history("TEST-own", SensorType.TEMPERATURE, a.getId(), null, at.plusSeconds(1)))
                    .hasSize(2);
        }
        assertThat(readings.findSourceHistory("TEST-own", SensorType.TEMPERATURE, a.getId(), null, null,
                PageRequest.of(0, 2))).hasSize(2);
    }

    @Test
    void evidenceCannotSubstituteAnotherZoneInSameFarm() {
        var sibling = sensor("TEST-sibling", own.getZone().getFarm());
        var r = row(sibling, a, at, 99);
        try (var scope = owner()) {
            assertThatThrownBy(() -> service.evidence("TEST-own", r.getId()))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Test
    void historicalNullSourceAndPhysicalIdentityStayUnknown() {
        row(own, null, at, 20);
        try (var scope = owner()) {
            var r = service.latest("TEST-own", SensorType.TEMPERATURE, null);
            assertThat(r.source()).isNull();
            assertThat(r.provenance().nodeId()).isNull();
            assertThat(r.provenance().streamId()).isNull();
        }
    }

    @Test
    void crossFarmAndExpertDeniedBeforeReturningEvidence() {
        var r = row(other, a, at, 99);
        try (var scope = owner()) {
            assertThatThrownBy(() -> service.evidence("TEST-other", r.getId())).isInstanceOf(ForbiddenException.class);
        }
        try (var scope = users.withIdentity(
                new CurrentUserContext.Identity("TEST-expert@example.invalid", Role.EXPERT, null, false))) {
            assertThatThrownBy(() -> service.latest("TEST-own", SensorType.TEMPERATURE, null))
                    .isInstanceOf(ForbiddenException.class);
        }
    }

    @AfterEach
    void rollback() {
        if (em != null) {
            em.getTransaction().rollback();
            em.close();
        }
    }

    @AfterAll
    void stop() throws Exception {
        if (factory != null) {
            factory.destroy();
        }
        if (!schema.matches("test_iot004_jpa_[a-f0-9]{32}")) {
            throw new IllegalStateException();
        }
        try (var db = TestDatabaseGuard.connection(); var st = db.createStatement()) {
            st.execute("DROP SCHEMA " + schema + " CASCADE");
        }
    }
}
