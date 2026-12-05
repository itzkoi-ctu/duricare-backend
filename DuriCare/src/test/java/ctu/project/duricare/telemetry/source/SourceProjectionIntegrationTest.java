package ctu.project.duricare.telemetry.source;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.farm.service.FarmZoneScopeLookupAdapter;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabMappingProgress;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabStreamMapping;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabStreamMappingRepository;
import ctu.project.duricare.telemetry.mqtt.service.MqttRoutingValidator;
import ctu.project.duricare.telemetry.repository.SensorRepository;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.dto.SourceDtos;
import ctu.project.duricare.telemetry.source.entity.SourceAssignment;
import ctu.project.duricare.telemetry.source.entity.SourceNode;
import ctu.project.duricare.telemetry.source.entity.SourceProvider;
import ctu.project.duricare.telemetry.source.entity.SourceStream;
import ctu.project.duricare.telemetry.source.exception.SourceIdentityException;
import ctu.project.duricare.telemetry.source.repository.SourceAssignmentRepository;
import ctu.project.duricare.telemetry.source.repository.SourceNodeRepository;
import ctu.project.duricare.telemetry.source.repository.SourceProviderRepository;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;
import ctu.project.duricare.telemetry.source.repository.SourceStreamRepository;
import ctu.project.duricare.telemetry.source.service.SourceRoutingService;
import ctu.project.duricare.testing.IsolatedDatabaseTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Real JPA routing proxy + PostgreSQL guards, with no transport, scheduler or model beans.
 */
@IsolatedDatabaseTest
class SourceProjectionIntegrationTest extends SourceDatabaseFixture {
    LocalContainerEntityManagerFactoryBean factory;
    TransactionTemplate tx;
    EntityManager em;
    SourceRoutingService routing;
    SourceAssignmentRepository assignments;
    IotLabStreamMappingRepository mappings;
    CurrentUserContext users;
    Long streamId, mappingId, sensorId;
    final Instant now = Instant.parse("2026-10-26T00:00:00Z");
    final AtomicLong tick = new AtomicLong();

    @BeforeEach
    void applicationFixture() throws Exception {
        var ds = new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"),
                System.getenv("IOTLAB_TEST_DB_USERNAME"), System.getenv("IOTLAB_TEST_DB_PASSWORD"));
        factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(ds);
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setPackagesToScan("ctu.project.duricare");
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create", "hibernate.default_schema", schema,
                "hibernate.physical_naming_strategy",
                "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy"));
        factory.afterPropertiesSet();
        // Deliberate guarded schema construction above is fixture-only. Migration is always explicit.
        expand();
        var emf = Objects.requireNonNull(factory.getObject());
        tx = new TransactionTemplate(new JpaTransactionManager(emf));
        em = SharedEntityManagerCreator.createSharedEntityManager(emf);
        var repos = new JpaRepositoryFactory(em);
        var streams = repos.getRepository(SourceStreamRepository.class);
        assignments = repos.getRepository(SourceAssignmentRepository.class);
        var providers = repos.getRepository(SourceProviderRepository.class);
        var sensors = repos.getRepository(SensorRepository.class);
        var zones = repos.getRepository(ZoneRepository.class);
        var accounts = repos.getRepository(UserRepository.class);
        mappings = repos.getRepository(IotLabStreamMappingRepository.class);
        users = new CurrentUserContext(new FarmZoneScopeLookupAdapter(zones));
        var target = new SourceRoutingService(streams, assignments, providers,
                repos.getRepository(SourceNodeRepository.class), sensors, users, accounts,
                new SourceSchemaCheck(new JdbcTemplate(ds), emf), new SourceIdentityProperties(true, false), mappings,
                new MqttRoutingValidator("durian/+/sensors"), new Clock() {
                    public ZoneId getZone() {
                        return ZoneOffset.UTC;
                    }

                    public Clock withZone(ZoneId zone) {
                        return this;
                    }

                    public Instant instant() {
                        return now.plusSeconds(tick.getAndIncrement());
                    }
                });
        var proxy = new ProxyFactory(target);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(
                new TransactionInterceptor(new JpaTransactionManager(emf), new AnnotationTransactionAttributeSource()));
        routing = (SourceRoutingService) proxy.getProxy();
        tx.executeWithoutResult(status -> {
            var actor = new User();
            actor.setEmail("test-projection@example.invalid");
            actor.setPasswordHash("TEST-hash");
            actor.setRole(Role.ADMIN);
            em.persist(actor);
            var farm = Farm.builder().name("TEST-projection").build();
            em.persist(farm);
            var zone = Zone.builder().code("TEST-A").farm(farm).build();
            em.persist(zone);
            var sensor = new Sensor();
            sensor.setZone(zone);
            sensor.setType(SensorType.TEMPERATURE);
            sensor.setUnit("C");
            em.persist(sensor);
            sensorId = sensor.getId();
            var p = new SourceProvider();
            p.setCode("TEST");
            p.setAdapterKind("IOTLAB_HTTP");
            p.setConfigRef("legacy-iotlab");
            p.setCreatedAt(now.minusSeconds(100));
            em.persist(p);
            var n = new SourceNode();
            n.setProviderId(p.getId());
            n.setKind("STATION");
            n.setExternalId("101");
            n.setCreatedAt(p.getCreatedAt());
            em.persist(n);
            var s = new SourceStream();
            s.setProviderId(p.getId());
            s.setNodeId(n.getId());
            s.setExternalNamespace("NODE:" + n.getId());
            s.setExternalId("1001");
            s.setSensorType(SensorType.TEMPERATURE);
            s.setCreatedAt(p.getCreatedAt());
            em.persist(s);
            streamId = s.getId();
            var a = new SourceAssignment();
            a.setSourceStreamId(streamId);
            a.setVersion(1L);
            a.setSensorId(sensorId);
            a.setZoneId(zone.getId());
            a.setFarmId(farm.getId());
            a.setSensorType(SensorType.TEMPERATURE);
            a.setEffectiveFrom(now.minusSeconds(10));
            a.setExpectedUnit("C");
            a.setExpectedExternalSensorId("100");
            a.setCreatedBy(actor.getId());
            a.setReason("TEST-initial");
            em.persist(a);
            em.flush();
            var m = new IotLabStreamMapping();
            m.setProviderId(p.getId());
            m.setSourceStreamId(streamId);
            m.setStreamId(1001L);
            m.setStationId(101L);
            m.setZone(zone);
            m.setSensorType(SensorType.TEMPERATURE);
            m.setExpectedSensorId(100L);
            m.setExpectedUnit("C");
            m.setEnabled(false);
            m.setLastResultTime(now.minusSeconds(60));
            m.setLastSuccessAt(now.minusSeconds(50));
            m.setLastError("TEST-blocked");
            m.setPendingFrom(now.minusSeconds(500));
            m.setPendingTo(now.minusSeconds(100));
            m.setPendingEnd(now);
            m.setLastObservedUnit("C");
            em.persist(m);
            em.flush();
            mappingId = m.getId();
            var state = IotLabMappingProgress.fresh(mappingId);
            state.setBlockedSince(now.minusSeconds(30));
            state.setRestartFrom(m.getPendingFrom());
            state.setConsecutiveFailures(3);
            state.setEmptyRuns(4);
            state.setFailureSignature("TEST");
            state.setObservedCadenceMillis(1200L);
            em.persist(state);
            var reading = new SensorReading();
            reading.setSensor(sensor);
            reading.setValue(27d);
            reading.setRecordAt(now.minusSeconds(100));
            em.persist(reading);
        });
    }

    SourceDtos.AssignmentResponse assign(String expected, boolean reactivate) {
        return assign(expected, reactivate, current().getVersion());
    }

    SourceDtos.AssignmentResponse assign(String expected, boolean reactivate, long version) {
        try (var scope = users.withIdentity(
                new CurrentUserContext.Identity("test-projection@example.invalid", Role.ADMIN, null, false))) {
            return routing.assign(streamId, new SourceDtos.AssignmentRequest(sensorId, version, "C", expected, null,
                    "TEST-update", reactivate));
        }
    }

    SourceAssignment current() {
        return tx.execute(s -> assignments.findBySourceStreamIdAndEffectiveToIsNull(streamId).orElseThrow());
    }

    String operational() throws Exception {
        return text(
                "select (to_jsonb(m)-array['expected_sensor_id','expected_unit','zone_id','sensor_type','enabled','version'])::text from iotlab_stream_mapping m where id="
                        + mappingId)
                + text("select to_jsonb(p)::text from iotlab_mapping_progress p where mapping_id=" + mappingId);
    }

    @ParameterizedTest
    @CsvSource(value = {"100,NULL", "100,200", "NULL,300", "NULL,NULL"}, nullValues = "NULL")
    void expectationTransitionsRemainConsistentAndPreserveOperationalState(String before, String after)
            throws Exception {
        if (before == null) {
            assign(null, false);
        }
        var previous = current();
        var state = operational();
        var readings = originals();
        long count = number("select count(*) from source_assignment");
        var history = text(
                "select (to_jsonb(a)-'effective_to')::text from source_assignment a where id=" + previous.getId());
        long mappingVersion = number("select version from iotlab_stream_mapping where id=" + mappingId);
        var result = assign(after, false);
        assertThat(current().getExpectedExternalSensorId()).isEqualTo(after);
        assertThat(text("select expected_sensor_id::text from iotlab_stream_mapping where id=" + mappingId))
                .isEqualTo(after);
        assertThat(number("select enabled::int from iotlab_stream_mapping where id=" + mappingId)).isZero();
        assertThat(operational()).isEqualTo(state);
        assertThat(originals()).isEqualTo(readings);
        boolean changed = !Objects.equals(before, after);
        assertThat(result.version()).isEqualTo(previous.getVersion() + (changed ? 1 : 0));
        assertThat(number("select count(*) from source_assignment")).isEqualTo(count + (changed ? 1 : 0));
        assertThat(
                text("select (to_jsonb(a)-'effective_to')::text from source_assignment a where id=" + previous.getId()))
                .isEqualTo(history);
        assertThat(number("select version from iotlab_stream_mapping where id=" + mappingId))
                .isEqualTo(mappingVersion + (changed ? 1 : 0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"bad", "0", "-1", "+1", "01", "9223372036854775808", "9999999999999999999999999"})
    void invalidIdentifiersReturnSafe400WithoutPartialWrites(String value) throws Exception {
        var before = operational();
        var a = current();
        assertThatThrownBy(() -> assign(value, false)).isInstanceOfSatisfying(SourceIdentityException.class, e -> {
            assertThat(e.getStatusCode().value()).isEqualTo(400);
            assertThat(e.getReason()).isEqualTo("SOURCE_EXPECTED_SENSOR_INVALID");
        });
        assertThat(current().getId()).isEqualTo(a.getId());
        assertThat(number("select count(*) from source_assignment")).isOne();
        assertThat(operational()).isEqualTo(before);
    }

    @Test
    void explicitReactivationIsOnlyPollingChangeAndNoOpDoesNotAppend() throws Exception {
        var a = current();
        var before = operational();
        var mVersion = number("select version from iotlab_stream_mapping where id=" + mappingId);
        assertThat(assign("100", false).id()).isEqualTo(a.getId());
        assertThat(number("select version from iotlab_stream_mapping where id=" + mappingId)).isEqualTo(mVersion);
        assertThat(assign("100", true).id()).isEqualTo(a.getId());
        assertThat(number("select enabled::int from iotlab_stream_mapping where id=" + mappingId)).isOne();
        assertThat(number("select count(*) from source_assignment")).isOne();
        assertThat(operational()).isEqualTo(before);
    }

    @Test
    void disabledMappingCannotBeMutatedOutsideAssignmentProjection() throws Exception {
        assertThatThrownBy(() -> sql("update iotlab_stream_mapping set expected_sensor_id=null where id=" + mappingId))
                .hasMessageContaining("SOURCE_MAPPING_ROUTE_MISMATCH");
        assertThat(current().getExpectedExternalSensorId()).isEqualTo("100");
    }

    @Test
    void nullableUnitProjectionAlsoClearsWithoutRetainingStaleConfiguration() throws Exception {
        try (var scope = users.withIdentity(
                new CurrentUserContext.Identity("test-projection@example.invalid", Role.ADMIN, null, false))) {
            routing.assign(streamId,
                    new SourceDtos.AssignmentRequest(sensorId, 1L, null, null, null, "TEST-clear", false));
        }
        assertThat(current().getExpectedUnit()).isNull();
        assertThat(current().getExpectedExternalSensorId()).isNull();
        assertThat(number(
                "select (expected_unit is null and expected_sensor_id is null)::int from iotlab_stream_mapping where id="
                        + mappingId))
                .isOne();
    }

    @Test
    void identicalAssignmentRepairsPreviouslyStaleProjectionWithoutAppendingHistory() throws Exception {
        var current = assign(null, false);
        var before = operational();
        // Reproduce only the reviewed historical defect inside this disposable fixture.
        sql("alter table iotlab_stream_mapping disable trigger iotlab_source_mapping_guard; update iotlab_stream_mapping set expected_sensor_id=100 where id="
                + mappingId + "; alter table iotlab_stream_mapping enable trigger iotlab_source_mapping_guard");
        assertThat(assign(null, false).id()).isEqualTo(current.id());
        assertThat(number("select count(*) from source_assignment")).isEqualTo(2);
        assertThat(number("select (expected_sensor_id is null)::int from iotlab_stream_mapping where id=" + mappingId))
                .isOne();
        assertThat(operational()).isEqualTo(before);
    }

    @Test
    void competingAssignmentsLeaveOneConsistentWinner() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var gate = new CyclicBarrier(2);
        var before = operational();
        try {
            var first = pool.submit(() -> race("200", gate));
            var second = pool.submit(() -> race("300", gate));
            assertThat(List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("OK", "SOURCE_ASSIGNMENT_VERSION");
            assertThat(current().getVersion()).isEqualTo(2);
            assertThat(text("select expected_sensor_id::text from iotlab_stream_mapping where id=" + mappingId))
                    .isEqualTo(current().getExpectedExternalSensorId());
            assertThat(number("select count(*) from source_assignment where effective_to is null")).isOne();
            assertThat(operational()).isEqualTo(before);
        } finally {
            pool.shutdownNow();
        }
    }

    String race(String value, CyclicBarrier gate) throws Exception {
        gate.await(10, TimeUnit.SECONDS);
        try {
            assign(value, false, 1);
            return "OK";
        } catch (SourceIdentityException conflict) {
            return conflict.getReason();
        }
    }

    @AfterEach
    void closeFactory() {
        if (factory != null) {
            factory.destroy();
        }
    }
    @Test
    void retiredNodeCannotBeAssigned() throws Exception {
        sql("UPDATE source_node SET retired_at='2026-10-26Z' WHERE id=(SELECT node_id FROM source_stream WHERE id="
                + streamId + ")");
        try (var scope = users.withIdentity(
                new CurrentUserContext.Identity("test-projection@example.invalid", Role.ADMIN, null, false))) {
            assertThatThrownBy(() -> routing.assign(streamId,
                    new SourceDtos.AssignmentRequest(sensorId, 1L, "C", "100", null, "TEST retirement")))
                    .isInstanceOf(SourceIdentityException.class).hasMessageContaining("SOURCE_NODE_RETIRED");
        }
        assertThat(number("SELECT count(*) FROM source_assignment WHERE source_stream_id=" + streamId)).isEqualTo(1);
    }

}
