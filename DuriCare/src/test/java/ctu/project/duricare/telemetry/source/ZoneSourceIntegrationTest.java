package ctu.project.duricare.telemetry.source;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.persistence.EntityManager;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.http.HttpStatus;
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
import ctu.project.duricare.farm.layout.config.FarmVisualSettings;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.farm.service.FarmZoneScopeLookupAdapter;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabMappingProgress;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabStreamMapping;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabStreamMappingRepository;
import ctu.project.duricare.telemetry.iotlab.service.IotLabSourceBindingService;
import ctu.project.duricare.telemetry.mqtt.service.MqttRoutingValidator;
import ctu.project.duricare.telemetry.repository.SensorRepository;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.config.ZoneSourceSettings;
import ctu.project.duricare.telemetry.source.config.ZoneSourceStartup;
import ctu.project.duricare.telemetry.source.dto.SourceDtos;
import ctu.project.duricare.telemetry.source.entity.SourceNode;
import ctu.project.duricare.telemetry.source.entity.SourceProvider;
import ctu.project.duricare.telemetry.source.entity.SourceStream;
import ctu.project.duricare.telemetry.source.exception.SourceIdentityException;
import ctu.project.duricare.telemetry.source.exception.ZoneSourceFailure;
import ctu.project.duricare.telemetry.source.repository.SourceAssignmentRepository;
import ctu.project.duricare.telemetry.source.repository.SourceNodeRepository;
import ctu.project.duricare.telemetry.source.repository.SourceProviderRepository;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;
import ctu.project.duricare.telemetry.source.repository.SourceStreamRepository;
import ctu.project.duricare.telemetry.source.repository.ZoneSourceCatalog;
import ctu.project.duricare.telemetry.source.repository.ZoneSourceDatabase;
import ctu.project.duricare.telemetry.source.service.SourceRegistryService;
import ctu.project.duricare.telemetry.source.service.SourceRoutingService;
import ctu.project.duricare.telemetry.source.service.ZoneSourceCodec;
import ctu.project.duricare.telemetry.source.service.ZoneSourceCodecTestAccess;
import ctu.project.duricare.telemetry.source.service.ZoneSourceReader;
import ctu.project.duricare.telemetry.source.service.ZoneSourceRoutingCoordinator;
import ctu.project.duricare.telemetry.source.service.ZoneSourceService;
import ctu.project.duricare.telemetry.source.service.ZoneSourceServiceTestAccess;
import ctu.project.duricare.testing.HistoricalJpaFixture;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.fail;
import static org.assertj.core.api.Assertions.from;
import static org.assertj.core.api.Assertions.in;

/** Actual PostgreSQL + shared JPA/JDBC transaction, limited runtime and no transport beans. */
@IsolatedDatabaseTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ZoneSourceIntegrationTest {
    final String suffix = UUID.randomUUID().toString().replace("-", "");
    final String app = "test_iotlab_" + suffix, privateSchema = "test_zs_ops_" + suffix, role = "test_zs_" + suffix;
    HikariDataSource ds;
    LocalContainerEntityManagerFactoryBean factory;
    EntityManager em;
    JpaTransactionManager manager;
    ZoneSourceDatabase db;
    ZoneSourceCatalog catalog;
    CurrentUserContext users;
    ZoneSourceRoutingCoordinator coordinator;
    SourceRoutingService routing;
    SourceRegistryService registry;
    IotLabSourceBindingService binding;
    ZoneSourceService service;
    ZoneSourceReader reader;
    JdbcTemplate root;
    long adminId;
    String email = "test-zs-" + suffix + "@example.invalid";
    final Clock clock = Clock.systemUTC();

    @BeforeAll
    void fixture() throws Exception {
        TestDatabaseGuard.validateConfigured();
        var bootstrap = new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"),
                System.getenv("IOTLAB_TEST_DB_USERNAME"), System.getenv("IOTLAB_TEST_DB_PASSWORD"));
        root = new JdbcTemplate(bootstrap);
        root.execute("CREATE SCHEMA " + app);
        HistoricalJpaFixture.model(app, true);
        root.execute(resource("iot-004-expand.sql").replace("__SCHEMA__", app));
        root.execute("CREATE ROLE " + role + " NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT NOBYPASSRLS");
        root.execute(resource("zone-source-expand.sql").replace("__APP_SCHEMA__", app).replace("__RUNTIME_ROLE__", role)
                .replace("duricare_source_ops", privateSchema));
        // Fixture-only runtime privileges for pre-existing application objects. New receipt grants remain exact.
        root.execute("GRANT USAGE ON SCHEMA " + app + " TO " + role);
        root.execute("GRANT SELECT,INSERT,UPDATE,DELETE ON ALL TABLES IN SCHEMA " + app + " TO " + role);
        root.execute("GRANT USAGE,SELECT ON ALL SEQUENCES IN SCHEMA " + app + " TO " + role);
        root.execute("GRANT EXECUTE ON ALL FUNCTIONS IN SCHEMA " + app + " TO " + role);
        for (String t : root.queryForList(
                "SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=? AND c.relrowsecurity",
                String.class, app)) {
            root.execute(
                    "CREATE POLICY test_runtime ON " + app + "." + t + " TO " + role + " USING(true) WITH CHECK(true)");
        }
        var config = new HikariConfig();
        config.setJdbcUrl(System.getenv("IOTLAB_TEST_DB_URL"));
        config.setUsername(System.getenv("IOTLAB_TEST_DB_USERNAME"));
        config.setPassword(System.getenv("IOTLAB_TEST_DB_PASSWORD"));
        config.setMaximumPoolSize(5);
        config.setMinimumIdle(1);
        config.setConnectionTimeout(1500);
        config.setSchema(app);
        config.setConnectionInitSql("SET ROLE " + role);
        ds = createPool(config);
        factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(ds);
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setPackagesToScan("ctu.project.duricare");
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "validate", "hibernate.default_schema", app,
                "hibernate.physical_naming_strategy",
                "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy"));
        factory.afterPropertiesSet();
        var emf = Objects.requireNonNull(factory.getObject());
        em = SharedEntityManagerCreator.createSharedEntityManager(emf);
        manager = new JpaTransactionManager(emf);
        manager.setDataSource(ds);
        var repos = new JpaRepositoryFactory(em);
        var zones = repos.getRepository(ZoneRepository.class);
        users = new CurrentUserContext(new FarmZoneScopeLookupAdapter(zones));
        var sourceSchema = new SourceSchemaCheck(new JdbcTemplate(ds), emf);
        db = new ZoneSourceDatabase(ds, manager, app, privateSchema);
        catalog = new ZoneSourceCatalog(db, sourceSchema);
        var settings = new ZoneSourceSettings(true);
        var identity = new SourceIdentityProperties(true, false);
        var mqtt = new MqttRoutingValidator("durian/+/sensors");
        coordinator = new ZoneSourceRoutingCoordinator(settings, db, users, em);
        registry = proxy(new SourceRegistryService(repos.getRepository(SourceProviderRepository.class),
                repos.getRepository(SourceNodeRepository.class), repos.getRepository(SourceStreamRepository.class),
                users, sourceSchema, identity, mqtt, clock));
        routing = proxy(new SourceRoutingService(repos.getRepository(SourceStreamRepository.class),
                repos.getRepository(SourceAssignmentRepository.class),
                repos.getRepository(SourceProviderRepository.class), repos.getRepository(SourceNodeRepository.class),
                repos.getRepository(SensorRepository.class), users, repos.getRepository(UserRepository.class),
                sourceSchema, identity, repos.getRepository(IotLabStreamMappingRepository.class), mqtt, clock,
                coordinator));
        binding = proxy(new IotLabSourceBindingService(identity, sourceSchema, users,
                repos.getRepository(SourceStreamRepository.class), repos.getRepository(SourceNodeRepository.class),
                repos.getRepository(SourceProviderRepository.class),
                repos.getRepository(SourceAssignmentRepository.class), repos.getRepository(SensorRepository.class),
                repos.getRepository(IotLabStreamMappingRepository.class), coordinator));
        service = new ZoneSourceService(settings, db, catalog, users, identity, new FarmVisualSettings(true), registry,
                routing, binding, coordinator);
        reader = new ZoneSourceReader(db, service, users, mqtt, new IotLabProperties(), clock);
        new TransactionTemplate(manager).executeWithoutResult(tx -> {
            var u = new User();
            u.setEmail(email);
            u.setPasswordHash("TEST-no-provider");
            u.setRole(Role.ADMIN);
            em.persist(u);
            em.flush();
            adminId = u.getId();
        });
    }
    HikariDataSource createPool(HikariConfig config) {
        return new HikariDataSource(config);
    }
    @SuppressWarnings("unchecked")
    <T> T proxy(T target) {
        var p = new ProxyFactory(target);
        p.setProxyTargetClass(true);
        p.addAdvice(new TransactionInterceptor(manager, new AnnotationTransactionAttributeSource()));
        return (T) p.getProxy();
    }
    String resource(String name) throws Exception {
        try (var in = Objects.requireNonNull(getClass().getResourceAsStream("/db/" + name))) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
    // Keep owned schemas/receipts for evidence. No volume or history deletion.
    @AfterAll
    void stopPool() {
        if (factory != null) {
            factory.destroy();
        }
        if (ds != null) {
            ds.close();
        }
    }
    CurrentUserContext.Scope admin() {
        return users.withIdentity(new CurrentUserContext.Identity(email, Role.ADMIN, null, false));
    }
    record Target(long farm, long zone, long sensor, String code, long provider, long stream) {
    }
    Target target() {
        return new TransactionTemplate(manager).execute(tx -> {
            var farm = Farm.builder().name("TEST-ZS").build();
            em.persist(farm);
            var z = Zone.builder().farm(farm).code("TEST-ZS-" + UUID.randomUUID()).build();
            em.persist(z);
            var sensor = new Sensor();
            sensor.setZone(z);
            sensor.setType(SensorType.TEMPERATURE);
            sensor.setUnit("C");
            em.persist(sensor);
            var p = new SourceProvider();
            p.setCode("TEST-" + UUID.randomUUID());
            p.setAdapterKind("MQTT");
            p.setConfigRef("legacy-mqtt");
            p.setCreatedAt(clock.instant());
            em.persist(p);
            em.flush();
            var stream = new SourceStream();
            stream.setProviderId(p.getId());
            stream.setExternalNamespace("TOPIC:durian/" + z.getCode() + "/sensors");
            stream.setExternalId("TEST-" + UUID.randomUUID());
            stream.setSensorType(SensorType.TEMPERATURE);
            stream.setCreatedAt(clock.instant());
            em.persist(stream);
            em.flush();
            return new Target(farm.getId(), z.getId(), sensor.getId(), z.getCode(), p.getId(), stream.getId());
        });
    }
    long second(Target t, boolean independent) {
        return new TransactionTemplate(manager).execute(tx -> {
            long p = t.provider();
            if (independent) {
                var provider = new SourceProvider();
                provider.setCode("TEST-" + UUID.randomUUID());
                provider.setAdapterKind("MQTT");
                provider.setConfigRef("legacy-mqtt");
                provider.setCreatedAt(clock.instant());
                em.persist(provider);
                em.flush();
                p = provider.getId();
            }
            var s = new SourceStream();
            s.setProviderId(p);
            s.setExternalNamespace("TOPIC:durian/" + t.code() + "/sensors");
            s.setExternalId("TEST-" + UUID.randomUUID());
            s.setSensorType(SensorType.TEMPERATURE);
            s.setCreatedAt(clock.instant());
            em.persist(s);
            em.flush();
            return s.getId();
        });
    }
    Map<String, Object> assign(Target t, long stream) {
        return new LinkedHashMap<>(
                ZoneSourceServiceTestAccess.map("contractVersion", "ZS-1", "operationId", UUID.randomUUID().toString(),
                        "kind", "ASSIGN", "reason", "TEST-reviewed", "zoneCode", t.code(), "sensorId", "" + t.sensor(),
                        "newStreamId", "" + stream, "newExpectedVersion", "0", "expectedCurrentAssignmentId", null,
                        "expectedCurrentState", "NONE", "expectedUnit", "C", "expectedExternalSensorId", null,
                        "mqttTopic", "durian/" + t.code() + "/sensors", "reactivatePolling", false));
    }
    ZoneSourceCodec.Command command(Map<String, Object> body) {
        return ZoneSourceCodec.parse(ZoneSourceCodecTestAccess.JSON.writeValueAsBytes(body));
    }
    long count(String table) {
        return db.jdbc().queryForObject(
                "SELECT count(*) FROM " + (table.equals("operation") ? db.receipts() : db.app(table)), Long.class);
    }
    long assignment(long stream) {
        return db.jdbc().queryForObject(
                "SELECT id FROM " + db.app("source_assignment") + " WHERE source_stream_id=? AND effective_to IS NULL",
                Long.class, stream);
    }
    void awaitDatabaseLock(String signature) throws Exception {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
        do {
            if (Boolean.TRUE.equals(root.queryForObject(
                    "SELECT exists(SELECT 1 FROM pg_stat_activity a WHERE a.datname=current_database() AND a.query LIKE ? AND cardinality(pg_blocking_pids(a.pid))>0)",
                    Boolean.class, "%" + signature + "%"))) {
                return;
            }
            Thread.sleep(10);
        } while (System.nanoTime() < until);
        fail("Second PostgreSQL connection did not enter the expected lock wait: " + signature);
    }
    @Test
    void startupExactLimitedRoleAndCatalogDrift() {
        try (var scope = admin()) {
            db.transaction(true, () -> {
                ZoneSourceServiceTestAccess.ready(service);
                assertThat(db.jdbc().queryForObject("SELECT current_user", String.class)).isEqualTo(role);
                assertThat(db.jdbc().queryForObject("SELECT has_table_privilege(?,'UPDATE,DELETE,TRUNCATE')",
                        Boolean.class, db.receipts())).isFalse();
                return null;
            });
            root.execute("CREATE INDEX test_drift ON " + db.receipts() + "(kind)");
            assertThatThrownBy(() -> service.operation(UUID.randomUUID())).isInstanceOf(ZoneSourceFailure.class)
                    .extracting("code").isEqualTo("ZS_SCHEMA_NOT_READY");
            root.execute("DROP INDEX " + privateSchema + ".test_drift");
            db.transaction(true, () -> {
                ZoneSourceServiceTestAccess.ready(service);
                return null;
            });
        }
    }
    @Test
    void beforeExpansionOffStartsOnFailsWithoutCreatingStorage() {
        var missing = new ZoneSourceDatabase(ds, manager, app, "test_zs_absent_" + suffix);
        var source = new SourceSchemaCheck(new JdbcTemplate(ds), Objects.requireNonNull(factory.getObject()));
        var missingCatalog = new ZoneSourceCatalog(missing, source);
        new ZoneSourceStartup(new ZoneSourceSettings(false), new SourceIdentityProperties(true, false),
                new FarmVisualSettings(true), missing, missingCatalog).afterSingletonsInstantiated();
        assertThatThrownBy(
                () -> new ZoneSourceStartup(new ZoneSourceSettings(true), new SourceIdentityProperties(true, false),
                        new FarmVisualSettings(true), missing, missingCatalog).afterSingletonsInstantiated())
                .isInstanceOf(ZoneSourceFailure.class);
        assertThat(root.queryForObject("SELECT to_regnamespace(?) IS NULL", Boolean.class, "test_zs_absent_" + suffix))
                .isTrue();
        new ZoneSourceStartup(new ZoneSourceSettings(true), new SourceIdentityProperties(true, false),
                new FarmVisualSettings(true), db, catalog).afterSingletonsInstantiated();
        assertThat(root.queryForObject(
                "SELECT count(*) FROM pg_constraint WHERE conrelid=?::regclass AND contype='u' AND convalidated AND pg_get_constraintdef(oid)='UNIQUE (source, external_id)'",
                Long.class, app + ".sensor_reading")).isEqualTo(1);
    }
    @Test
    void receiptOwnerCannotMutateAndPoolLimitIsEnforced() {
        var t = target();
        try (var scope = admin()) {
            var c = command(assign(t, t.stream()));
            service.command(c);
            assertThatThrownBy(() -> root.update(
                    "UPDATE " + db.receipts() + " SET reason='TEST-overwrite' WHERE actor_id=? AND operation_id=?",
                    adminId, c.operationId())).hasMessageContaining("ZS_OPERATION_IMMUTABLE");
            assertThatThrownBy(
                    () -> root.update("DELETE FROM " + db.receipts() + " WHERE actor_id=? AND operation_id=?", adminId,
                            c.operationId()))
                    .hasMessageContaining("ZS_OPERATION_IMMUTABLE");
            ds.setConnectionTimeout(6000);
            var connections = new ArrayList<Connection>();
            try {
                for (int i = 0; i < 5; i++) {
                    connections.add(ds.getConnection());
                }
                long start = System.nanoTime();
                assertThatThrownBy(() -> service.operation(c.operationId())).isInstanceOf(ZoneSourceFailure.class)
                        .extracting("code").isEqualTo("ZS_SCHEMA_NOT_READY");
                assertThatThrownBy(() -> service.command(c)).isInstanceOf(ZoneSourceFailure.class).extracting("code")
                        .isEqualTo("ZS_SCHEMA_NOT_READY");
                assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(1));
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            } finally {
                for (var connection : connections) {
                    try {
                        connection.close();
                    } catch (SQLException e) {
                        throw new IllegalStateException(e);
                    }
                }
                ds.setConnectionTimeout(1500);
            }
            assertThat(service.operation(c.operationId())).containsEntry("reason", "TEST-reviewed");
        }
    }
    @Test
    void missingLegacyUniqueFailsClosedWithoutSwitch() {
        String name = root.queryForObject(
                "SELECT conname FROM pg_constraint WHERE conrelid=?::regclass AND contype='u' AND pg_get_constraintdef(oid)='UNIQUE (source, external_id)'",
                String.class, app + ".sensor_reading");
        assertThat(name).matches("[a-zA-Z0-9_]+");
        root.execute("ALTER TABLE " + db.app("sensor_reading") + " DROP CONSTRAINT " + name);
        try (var scope = admin()) {
            assertThatThrownBy(() -> service.operation(UUID.randomUUID())).isInstanceOf(ZoneSourceFailure.class)
                    .extracting("code").isEqualTo("ZS_SCHEMA_NOT_READY");
        } finally {
            root.execute("ALTER TABLE " + db.app("sensor_reading") + " ADD CONSTRAINT " + name
                    + " UNIQUE(source,external_id)");
        }
    }
    @Test
    void assignReceiptReplayPrivateRecoveryAndNoOp() {
        var t = target();
        var c = command(assign(t, t.stream()));
        try (var scope = admin()) {
            long before = count("operation");
            var first = service.command(c);
            assertThat(first.replayed()).isFalse();
            assertThat(assignment(t.stream())).isPositive();
            var replay = service.command(c);
            assertThat(replay.replayed()).isTrue();
            assertThat(count("operation")).isEqualTo(before + 1);
            assertThat(ZoneSourceCodecTestAccess.JSON.writeValueAsString(service.operation(c.operationId())))
                    .contains("HISTORICAL_APPLIED");
            var changed = new LinkedHashMap<>(c.body());
            changed.put("operationId", c.operationId().toString());
            changed.put("reason", "TEST-different");
            assertThatThrownBy(() -> service.command(command(changed))).isInstanceOf(ZoneSourceFailure.class)
                    .extracting("code").isEqualTo("ZS_OPERATION_BODY_CONFLICT");
            var noOp = assign(t, t.stream());
            noOp.put("newExpectedVersion", "1");
            noOp.put("expectedCurrentState", "OPEN");
            noOp.put("expectedCurrentAssignmentId", "" + assignment(t.stream()));
            assertThat(service.command(command(noOp)).receipt().get("effects").toString())
                    .contains("assignmentOpened=false");
            assertThatThrownBy(() -> service.operation(UUID.randomUUID())).isInstanceOf(ZoneSourceFailure.class)
                    .extracting("status").isEqualTo(404);
        }
        try (var scope = users.withIdentity(new CurrentUserContext.Identity(email, Role.OWNER, t.farm(), false))) {
            assertThatThrownBy(() -> service.operation(c.operationId())).isInstanceOf(ForbiddenException.class);
        }
    }
    @Test
    void replaceDisableAuditHistoryAndReopenStale() {
        var t = target();
        long second = second(t, true);
        try (var scope = admin()) {
            service.command(command(assign(t, t.stream())));
            long old = assignment(t.stream());
            var replace = assign(t, second);
            replace.putAll(ZoneSourceServiceTestAccess.map("kind", "REPLACE", "oldStreamId", "" + t.stream(),
                    "oldAssignmentId", "" + old, "oldExpectedVersion", "1"));
            service.command(command(replace));
            assertThat(db.jdbc().queryForObject(
                    "SELECT a.effective_to=b.effective_from FROM " + db.app("source_assignment") + " a JOIN "
                            + db.app("source_assignment") + " b ON b.source_stream_id=? WHERE a.id=?",
                    Boolean.class, second, old)).isTrue();
            long id = assignment(second);
            var disable = ZoneSourceServiceTestAccess.map("contractVersion", "ZS-1", "operationId",
                    UUID.randomUUID().toString(), "kind", "DISABLE", "reason", "TEST-close", "zoneCode", t.code(),
                    "sensorId", "" + t.sensor(), "oldStreamId", "" + second, "oldAssignmentId", "" + id,
                    "oldExpectedVersion", "1");
            service.command(command(disable));
            assertThat(reader.assignments(t.code(), Map.of("sensorId", new String[]{"" + t.sensor()})).toString())
                    .contains("RECORDED", "TEST-close");
            assertThatThrownBy(() -> service.command(command(assign(t, second)))).isInstanceOf(ZoneSourceFailure.class)
                    .extracting("code").isEqualTo("ZS_ASSIGNMENT_CONFLICT");
            var reopen = assign(t, second);
            reopen.put("newExpectedVersion", "1");
            reopen.put("expectedCurrentState", "CLOSED");
            reopen.put("expectedCurrentAssignmentId", "" + id);
            service.command(command(reopen));
            assertThat(db.jdbc().queryForObject("SELECT version FROM " + db.app("source_assignment") + " WHERE id=?",
                    Long.class, assignment(second))).isEqualTo(2);
        }
    }
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void ambiguousAcrossEligibleProvidersRejected(boolean independent) {
        var t = target();
        long other = second(t, independent);
        try (var scope = admin()) {
            service.command(command(assign(t, t.stream())));
            long receipts = count("operation");
            assertThatThrownBy(() -> service.command(command(assign(t, other)))).isInstanceOf(ZoneSourceFailure.class)
                    .extracting("code").isEqualTo("ZS_MQTT_CHANNEL_AMBIGUOUS");
            assertThat(count("operation")).isEqualTo(receipts);
        }
    }
    @Test
    void ownerRedactionCrossFarmAndHistoricalNullEvidence() {
        var t = target();
        try (var scope = admin()) {
            service.command(command(assign(t, t.stream())));
        }
        root.update("INSERT INTO " + db.app("sensor_reading") + "(sensor_id,value,record_at) VALUES(?,27,now())",
                t.sensor());
        try (var scope = users.withIdentity(
                new CurrentUserContext.Identity("TEST-owner@example.invalid", Role.OWNER, t.farm(), false))) {
            String result = ZoneSourceCodecTestAccess.JSON.writeValueAsString(reader.status(t.code(), Map.of()));
            assertThat(result).contains("NEVER_RECORDED", "LEGACY_MQTT_COMPATIBLE").doesNotContain("createdBy",
                    "reason", "mqttTopic", "expectedExternalSensorId", "configRef", "latestAssignmentVersion");
            assertThatThrownBy(() -> reader.nodes(Map.of("providerId", new String[]{"" + t.provider()})))
                    .isInstanceOf(ForbiddenException.class);
        }
        try (var scope = users.withIdentity(
                new CurrentUserContext.Identity("TEST-other@example.invalid", Role.OWNER, t.farm() + 100000, false))) {
            assertThatThrownBy(() -> reader.status(t.code(), Map.of())).isInstanceOf(ForbiddenException.class);
        }
        try (var scope = users.withIdentity(
                new CurrentUserContext.Identity("TEST-expert@example.invalid", Role.EXPERT, null, false))) {
            assertThatThrownBy(() -> reader.status(t.code(), Map.of())).isInstanceOf(ForbiddenException.class);
        }
    }
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4, 5, 6, 7})
    void twoConnectionsNewAndLegacyCannotBypassSensorExclusion(int variant) throws Exception {
        var t = target();
        long other = second(t, variant % 2 == 1);
        boolean firstLegacy = variant >= 2 && variant < 4;
        long firstStream = variant >= 6 ? other : t.stream(), secondStream = variant >= 6 ? t.stream() : other;
        var held = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            // First real routing transaction retains its exclusion lock after the actual insert.
            var first = pool.submit(() -> {
                try (var scope = admin()) {
                    return new TransactionTemplate(manager).execute(tx -> {
                        if (firstLegacy) {
                            routing.assign(firstStream, new SourceDtos.AssignmentRequest(t.sensor(), 0L, "C", null,
                                    "durian/" + t.code() + "/sensors", "TEST-legacy", false));
                        } else {
                            service.command(command(assign(t, firstStream)));
                        }
                        held.countDown();
                        try {
                            if (!release.await(1500, TimeUnit.MILLISECONDS)) {
                                throw new IllegalStateException("TEST-release-timeout");
                            }
                        } catch (InterruptedException e) {
                            throw new IllegalStateException(e);
                        }
                        return true;
                    });
                }
            });
            assertThat(held.await(5, TimeUnit.SECONDS)).isTrue();
            var second = pool.submit(() -> {
                try (var scope = admin()) {
                    try {
                        if (firstLegacy || variant >= 4) {
                            service.command(command(assign(t, secondStream)));
                        } else {
                            routing.assign(secondStream, new SourceDtos.AssignmentRequest(t.sensor(), 0L, "C", null,
                                    "durian/" + t.code() + "/sensors", "TEST-legacy", false));
                        }
                        return "UNEXPECTED_SUCCESS";
                    } catch (ZoneSourceFailure e) {
                        return e.code();
                    } catch (SourceIdentityException e) {
                        return e.getReason();
                    }
                }
            });
            awaitDatabaseLock(app + ".sensor");
            assertThat(second.isDone()).isFalse();
            release.countDown();
            assertThat(first.get(5, TimeUnit.SECONDS)).isTrue();
            assertThat(second.get(5, TimeUnit.SECONDS)).contains("MQTT_CHANNEL_AMBIGUOUS");
            assertThat(
                    db.jdbc()
                            .queryForObject("SELECT count(*) FROM " + db.app("source_assignment")
                                    + " WHERE sensor_id=? AND effective_to IS NULL", Long.class, t.sensor()))
                    .isEqualTo(1);
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }
    @Test
    void registryCommandsNodePageAndActorPrivateReceipt() {
        var t = target();
        var request = ZoneSourceServiceTestAccess.map("contractVersion", "ZS-1", "operationId",
                UUID.randomUUID().toString(), "kind", "REGISTER_NODE", "providerId", "" + t.provider(), "nodeKind",
                "DEVICE", "externalId", "TEST-device", "reason", "TEST-register");
        var command = command(request);
        try (var scope = admin()) {
            var receipt = service.command(command);
            assertThat(receipt.receipt().get("after").toString()).contains("TEST-device");
            assertThat(reader.nodes(Map.of("providerId", new String[]{"" + t.provider()}, "limit", new String[]{"1"}))
                    .toString()).contains("TEST-device");
            request.put("operationId", UUID.randomUUID().toString());
            assertThatThrownBy(() -> service.command(command(request))).isInstanceOf(ZoneSourceFailure.class)
                    .extracting("code").isEqualTo("ZS_IDENTITY_CONFLICT");
        }
        String other = "test-other-" + suffix + "@example.invalid";
        new TransactionTemplate(manager).executeWithoutResult(tx -> {
            var u = new User();
            u.setEmail(other);
            u.setPasswordHash("TEST");
            u.setRole(Role.ADMIN);
            em.persist(u);
        });
        try (var scope = users.withIdentity(new CurrentUserContext.Identity(other, Role.ADMIN, null, false))) {
            assertThatThrownBy(() -> service.operation(command.operationId())).isInstanceOf(ZoneSourceFailure.class)
                    .extracting("code").isEqualTo("ZS_OPERATION_NOT_FOUND");
        }
    }
    @Test
    void retiredStreamCanCloseButCannotReopen() {
        var t = target();
        try (var scope = admin()) {
            service.command(command(assign(t, t.stream())));
            long id = assignment(t.stream());
            root.update("UPDATE " + db.app("source_stream") + " SET retired_at=now() WHERE id=?", t.stream());
            var disable = ZoneSourceServiceTestAccess.map("contractVersion", "ZS-1", "operationId",
                    UUID.randomUUID().toString(), "kind", "DISABLE", "reason", "TEST-close-retired", "zoneCode",
                    t.code(), "sensorId", "" + t.sensor(), "oldStreamId", "" + t.stream(), "oldAssignmentId", "" + id,
                    "oldExpectedVersion", "1");
            service.command(command(disable));
            var reopen = assign(t, t.stream());
            reopen.put("newExpectedVersion", "1");
            reopen.put("expectedCurrentState", "CLOSED");
            reopen.put("expectedCurrentAssignmentId", "" + id);
            assertThatThrownBy(() -> service.command(command(reopen))).isInstanceOf(ZoneSourceFailure.class)
                    .extracting("code").isEqualTo("ZS_SOURCE_RETIRED");
        }
    }
    @Test
    void failedReplacementRollsBackCloseAndReceipt() {
        var t = target();
        long next = second(t, false);
        try (var scope = admin()) {
            service.command(command(assign(t, t.stream())));
            long id = assignment(t.stream()), receipts = count("operation");
            // Commit-time fixture failure proves the transaction includes close, open and receipt.
            root.execute("CREATE FUNCTION " + app
                    + ".test_deferred_fail() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.source_stream_id="
                    + next + " THEN RAISE EXCEPTION 'TEST_DEFERRED_FAILURE'; END IF; RETURN NEW; END $$");
            root.execute("CREATE CONSTRAINT TRIGGER test_deferred AFTER INSERT ON " + db.app("source_assignment")
                    + " DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION " + app + ".test_deferred_fail()");
            var replace = assign(t, next);
            replace.putAll(ZoneSourceServiceTestAccess.map("kind", "REPLACE", "oldStreamId", "" + t.stream(),
                    "oldAssignmentId", "" + id, "oldExpectedVersion", "1"));
            try {
                assertThatThrownBy(() -> service.command(command(replace))).isInstanceOf(ZoneSourceFailure.class)
                        .extracting("code").isEqualTo("ZS_STORE_UNAVAILABLE");
            } finally {
                root.execute("DROP TRIGGER test_deferred ON " + db.app("source_assignment"));
                root.execute("DROP FUNCTION " + app + ".test_deferred_fail()");
            }
            assertThat(assignment(t.stream())).isEqualTo(id);
            assertThat(count("operation")).isEqualTo(receipts);
            assertThat(db.jdbc().queryForObject(
                    "SELECT count(*) FROM " + db.app("source_assignment") + " WHERE source_stream_id=?", Long.class,
                    next)).isZero();
        }
    }
    @Test
    void sameOperationConcurrentReplayAndGet404BeforeCommit() throws Exception {
        var t = target();
        var command = command(assign(t, t.stream()));
        var pool = Executors.newFixedThreadPool(2);
        var held = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try {
            var first = pool.submit(() -> {
                try (var scope = admin()) {
                    return new TransactionTemplate(manager).execute(tx -> {
                        var result = service.command(command);
                        held.countDown();
                        try {
                            release.await(1500, TimeUnit.MILLISECONDS);
                        } catch (InterruptedException e) {
                            throw new IllegalStateException(e);
                        }
                        return result;
                    });
                }
            });
            assertThat(held.await(5, TimeUnit.SECONDS)).isTrue();
            try (var scope = admin()) {
                assertThatThrownBy(() -> service.operation(command.operationId())).isInstanceOf(ZoneSourceFailure.class)
                        .extracting("code").isEqualTo("ZS_OPERATION_NOT_FOUND");
            }
            var second = pool.submit(() -> {
                try (var scope = admin()) {
                    return service.command(command);
                }
            });
            awaitDatabaseLock("pg_advisory_xact_lock");
            assertThat(second.isDone()).isFalse();
            release.countDown();
            assertThat(first.get(5, TimeUnit.SECONDS).replayed()).isFalse();
            assertThat(second.get(5, TimeUnit.SECONDS).replayed()).isTrue();
            assertThat(db.jdbc().queryForObject(
                    "SELECT count(*) FROM " + db.app("source_assignment") + " WHERE source_stream_id=?", Long.class,
                    t.stream())).isEqualTo(1);
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void iotlabInitialBindingPreservesPendingAndOnlyExplicitlyReactivates(boolean reactivate) {
        var t = target();
        long[] ids = new TransactionTemplate(manager).execute(tx -> {
            var p = new SourceProvider();
            p.setCode("TEST-IOT-" + UUID.randomUUID());
            p.setAdapterKind("IOTLAB_HTTP");
            p.setConfigRef("legacy-iotlab");
            p.setCreatedAt(clock.instant());
            em.persist(p);
            em.flush();
            var n = new SourceNode();
            n.setProviderId(p.getId());
            n.setKind("STATION");
            n.setExternalId("101");
            n.setCreatedAt(clock.instant());
            em.persist(n);
            em.flush();
            var s = new SourceStream();
            s.setProviderId(p.getId());
            s.setNodeId(n.getId());
            s.setExternalNamespace("NODE:" + n.getId());
            s.setExternalId("" + (900000 + t.sensor()));
            s.setSensorType(SensorType.TEMPERATURE);
            s.setCreatedAt(clock.instant());
            em.persist(s);
            var m = new IotLabStreamMapping();
            m.setStationId(101L);
            m.setStreamId(900000 + t.sensor());
            m.setZone(em.find(Zone.class, t.zone()));
            m.setSensorType(SensorType.TEMPERATURE);
            m.setExpectedUnit("C");
            m.setExpectedSensorId(null);
            m.setEnabled(false);
            m.setPendingFrom(Instant.parse("2026-11-01T00:00:00Z"));
            m.setPendingTo(Instant.parse("2026-11-02T00:00:00Z"));
            m.setPendingEnd(Instant.parse("2026-11-03T00:00:00Z"));
            em.persist(m);
            em.flush();
            var g = IotLabMappingProgress.fresh(m.getId());
            g.setBlockedSince(clock.instant());
            g.setConsecutiveFailures(3);
            em.persist(g);
            em.flush();
            return new long[]{s.getId(), m.getId(), m.getVersion()};
        });
        String before = db.jdbc().queryForObject(
                "SELECT (to_jsonb(m)-ARRAY['provider_id','source_stream_id','enabled','version'])::text FROM "
                        + db.app("iotlab_stream_mapping") + " m WHERE id=?",
                String.class, ids[1]);
        var request = assign(t, ids[0]);
        request.putAll(ZoneSourceServiceTestAccess.map("mqttTopic", null, "reactivatePolling", reactivate, "mappingId",
                "" + ids[1], "expectedMappingVersion", "" + ids[2], "bindIfUnbound", true));
        try (var scope = admin()) {
            service.command(command(request));
            assertThat(db.jdbc().queryForObject(
                    "SELECT enabled FROM " + db.app("iotlab_stream_mapping") + " WHERE id=?", Boolean.class, ids[1]))
                    .isEqualTo(reactivate);
            assertThat(db.jdbc().queryForObject(
                    "SELECT (to_jsonb(m)-ARRAY['provider_id','source_stream_id','enabled','version'])::text FROM "
                            + db.app("iotlab_stream_mapping") + " m WHERE id=?",
                    String.class, ids[1])).isEqualTo(before);
            assertThat(reader.status(t.code(), Map.of()).toString()).contains("BLOCKED", "IOTLAB_BOUND_MAPPING");
            // A distinct valid MQTT channel on the same logical Sensor remains allowed.
            service.command(command(assign(t, t.stream())));
            assertThat(
                    db.jdbc()
                            .queryForObject("SELECT count(*) FROM " + db.app("source_assignment")
                                    + " WHERE sensor_id=? AND effective_to IS NULL", Long.class, t.sensor()))
                    .isEqualTo(2);
        }
    }
    @Test
    void exactTupleReceiptOrderDiffersFromMeasurementAndNewAssignmentDoesNotBorrow() {
        var t = target();
        try (var scope = admin()) {
            service.command(command(assign(t, t.stream())));
            long a = assignment(t.stream());
            var now = clock.instant();
            String insert = "INSERT INTO " + db.app("sensor_reading")
                    + "(sensor_id,value,record_at,source,identity_version,source_stream_id,source_assignment_id,received_at,accepted_at,receipt_id,time_basis,identity_assurance) VALUES(?,27,?,'MQTT',1,?,?,?,?,?,'SERVER_RECEIVED_TIME','ROUTING_ONLY') RETURNING id";
            long first = root.queryForObject(insert, Long.class, t.sensor(), Timestamp.from(now.minusSeconds(60)),
                    t.stream(), a, Timestamp.from(now.minusSeconds(10)), Timestamp.from(now), UUID.randomUUID());
            long last = root.queryForObject(insert, Long.class, t.sensor(), Timestamp.from(now.minusSeconds(3600)),
                    t.stream(), a, Timestamp.from(now), Timestamp.from(now), UUID.randomUUID());
            String status = ZoneSourceCodecTestAccess.JSON.writeValueAsString(reader.status(t.code(), Map.of()));
            assertThat(status)
                    .contains("\"readingId\":\"" + last + "\"", "RECORDED_RECENTLY", "SERVER_METRIC_PROCESSING")
                    .doesNotContain("\"readingId\":\"" + first + "\"");
            var close = ZoneSourceServiceTestAccess.map("contractVersion", "ZS-1", "operationId",
                    UUID.randomUUID().toString(), "kind", "DISABLE", "reason", "TEST-history", "zoneCode", t.code(),
                    "sensorId", "" + t.sensor(), "oldStreamId", "" + t.stream(), "oldAssignmentId", "" + a,
                    "oldExpectedVersion", "1");
            service.command(command(close));
            var open = assign(t, t.stream());
            open.put("newExpectedVersion", "1");
            open.put("expectedCurrentState", "CLOSED");
            open.put("expectedCurrentAssignmentId", "" + a);
            service.command(command(open));
            assertThat(reader.status(t.code(), Map.of()).toString()).contains("NEVER_RECORDED")
                    .doesNotContain("RECORDED_RECENTLY");
            assertThat(reader.assignments(t.code(), Map.of("sensorId", new String[]{"" + t.sensor()})).toString())
                    .contains("RECORDED_RECENTLY", "NEVER_RECORDED");
            assertThat(db.jdbc().queryForObject(
                    "SELECT count(*) FROM " + db.app("sensor_reading") + " WHERE sensor_id=?", Long.class, t.sensor()))
                    .isEqualTo(2);
        }
    }
    @Test
    void poolExhaustionIsBoundedAndPreservesRecoveryKey() throws Exception {
        var t = target();
        var c = command(assign(t, t.stream()));
        var held = new ArrayList<Connection>();
        try (var scope = admin()) {
            for (int i = 0; i < 5; i++) {
                held.add(ds.getConnection());
            }
            long start = System.nanoTime();
            assertThatThrownBy(() -> service.command(c)).isInstanceOf(ZoneSourceFailure.class).extracting("code")
                    .isEqualTo("ZS_STORE_UNAVAILABLE");
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(5));
        } finally {
            for (var connection : held) {
                connection.close();
            }
        }
        try (var scope = admin()) {
            assertThatThrownBy(() -> service.operation(c.operationId())).isInstanceOf(ZoneSourceFailure.class)
                    .extracting("code").isEqualTo("ZS_OPERATION_NOT_FOUND");
            assertThat(service.command(c).replayed()).isFalse();
        }
    }
    @Test
    void sensorLockTimeoutRollsBackAndSameKeyCanRecover() throws Exception {
        var t = target();
        var c = command(assign(t, t.stream()));
        try (var hold = TestDatabaseGuard.connection()) {
            hold.setAutoCommit(false);
            try (var stmt = hold
                    .prepareStatement("SELECT id FROM " + db.app("sensor") + " WHERE id=? FOR NO KEY UPDATE")) {
                stmt.setLong(1, t.sensor());
                stmt.execute();
            }
            try (var scope = admin()) {
                long start = System.nanoTime();
                assertThatThrownBy(() -> service.command(c)).isInstanceOf(ZoneSourceFailure.class).extracting("code")
                        .isEqualTo("ZS_STORE_UNAVAILABLE");
                assertThat(Duration.ofNanos(System.nanoTime() - start)).isBetween(Duration.ofMillis(1500),
                        Duration.ofSeconds(5));
                assertThatThrownBy(() -> service.operation(c.operationId())).isInstanceOf(ZoneSourceFailure.class)
                        .extracting("code").isEqualTo("ZS_OPERATION_NOT_FOUND");
            } finally {
                hold.rollback();
            }
        }
        try (var scope = admin()) {
            assertThat(service.command(c).replayed()).isFalse();
        }
    }
    @Test
    void replacementExcludesConcurrentOtherStreamAndPreservesChosenWinner() throws Exception {
        var t = target();
        long next = second(t, true), other = second(t, false);
        long old;
        try (var scope = admin()) {
            service.command(command(assign(t, t.stream())));
            old = assignment(t.stream());
        }
        var replace = assign(t, next);
        replace.putAll(ZoneSourceServiceTestAccess.map("kind", "REPLACE", "oldStreamId", "" + t.stream(),
                "oldAssignmentId", "" + old, "oldExpectedVersion", "1"));
        var held = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> {
                try (var scope = admin()) {
                    return new TransactionTemplate(manager).execute(tx -> {
                        var r = service.command(command(replace));
                        held.countDown();
                        try {
                            release.await(1500, TimeUnit.MILLISECONDS);
                        } catch (InterruptedException e) {
                            throw new IllegalStateException(e);
                        }
                        return r;
                    });
                }
            });
            assertThat(held.await(5, TimeUnit.SECONDS)).isTrue();
            var second = pool.submit(() -> {
                try (var scope = admin()) {
                    try {
                        service.command(command(assign(t, other)));
                        return "UNEXPECTED_SUCCESS";
                    } catch (ZoneSourceFailure e) {
                        return e.code();
                    }
                }
            });
            awaitDatabaseLock(app + ".sensor");
            assertThat(second.isDone()).isFalse();
            release.countDown();
            assertThat(first.get(5, TimeUnit.SECONDS).replayed()).isFalse();
            assertThat(second.get(5, TimeUnit.SECONDS)).isEqualTo("ZS_MQTT_CHANNEL_AMBIGUOUS");
            assertThat(assignment(next)).isPositive();
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }
    @Test
    void statusOverflowReturnsNoPartialResultAndIsNotWriteQuota() {
        var t = target();
        root.update(
                "INSERT INTO " + db.app("source_stream")
                        + "(provider_id,external_namespace,external_id,sensor_type,created_at) SELECT ?,'TOPIC:durian/"
                        + t.code() + "/sensors','TEST-overflow-'||g,'TEMPERATURE',now() FROM generate_series(1,101) g",
                t.provider());
        root.update("INSERT INTO " + db.app("source_assignment")
                + "(source_stream_id,version,sensor_id,zone_id,farm_id,sensor_type,effective_from,created_by,reason,mqtt_topic) SELECT s.id,1,?,?,?,'TEMPERATURE',now(),?,'TEST-preexisting-overflow',? FROM "
                + db.app("source_stream") + " s WHERE s.provider_id=? AND s.external_id LIKE 'TEST-overflow-%'",
                t.sensor(), t.zone(), t.farm(), adminId, "durian/" + t.code() + "/sensors", t.provider());
        try (var scope = admin()) {
            assertThatThrownBy(() -> reader.status(t.code(), Map.of())).isInstanceOf(ZoneSourceFailure.class)
                    .extracting("code").isEqualTo("ZS_STATUS_OVERFLOW");
        }
    }
    @Test
    void concurrentEmptyZoneFarmChangeCannotReusePriorOwnerAuthorization() {
        var t = target();
        var other = target();
        var observed = Mockito.spy(users);
        var calls = new AtomicInteger();
        Mockito.doAnswer(i -> {
            i.callRealMethod();
            if (calls.incrementAndGet() == 2) {
                root.update("UPDATE " + app + ".zone SET farm_id=? WHERE id=?", other.farm(), t.zone());
            }
            return null;
        }).when(observed).assertZoneAccess(t.code());
        var scoped = new ZoneSourceReader(db, service, observed, new MqttRoutingValidator("durian/+/sensors"),
                new IotLabProperties(), clock);
        try (var identity = users.withIdentity(
                new CurrentUserContext.Identity("test-owner@example.invalid", Role.OWNER, t.farm(), false))) {
            assertThatThrownBy(() -> scoped.status(t.code(), Map.of())).isInstanceOf(ForbiddenException.class);
        }
    }
    @Test
    void sourceReadinessFailureRemains503SchemaNotConflict() {
        var t = target();
        var unavailable = Mockito.mock(ZoneSourceCatalog.class);
        Mockito.doThrow(new SourceIdentityException(HttpStatus.SERVICE_UNAVAILABLE, "SOURCE_SCHEMA_NOT_READY"))
                .when(unavailable).requireReady();
        var controlled = new ZoneSourceService(new ZoneSourceSettings(true), db, unavailable, users,
                new SourceIdentityProperties(true, false), new FarmVisualSettings(true), registry, routing, binding,
                coordinator);
        try (var scope = admin()) {
            assertThatThrownBy(() -> controlled.command(command(assign(t, t.stream()))))
                    .isInstanceOf(ZoneSourceFailure.class).extracting("code").isEqualTo("ZS_SCHEMA_NOT_READY");
        }
    }
}
