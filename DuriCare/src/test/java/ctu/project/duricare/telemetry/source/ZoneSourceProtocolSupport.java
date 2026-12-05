package ctu.project.duricare.telemetry.source;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.postgresql.PGConnection;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.layout.config.FarmVisualSettings;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabMappingProgress;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabStreamMapping;
import ctu.project.duricare.telemetry.mqtt.service.MqttRoutingValidator;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.config.ZoneSourceSettings;
import ctu.project.duricare.telemetry.source.entity.SourceNode;
import ctu.project.duricare.telemetry.source.entity.SourceProvider;
import ctu.project.duricare.telemetry.source.entity.SourceStream;
import ctu.project.duricare.telemetry.source.repository.ZoneSourceCatalog;
import ctu.project.duricare.telemetry.source.service.ZoneSourceCodec;
import ctu.project.duricare.telemetry.source.service.ZoneSourceCodecTestAccess;
import ctu.project.duricare.telemetry.source.service.ZoneSourceReader;
import ctu.project.duricare.telemetry.source.service.ZoneSourceService;
import ctu.project.duricare.telemetry.source.service.ZoneSourceServiceTestAccess;

/** Test-only real-connection trace/fault seam. No application hook or new dependency. */
final class ZoneSourceProtocolSupport implements AutoCloseable {
    static final AtomicLong RAW_STREAM = new AtomicLong(1000000000L);
    final Trace trace = new Trace();
    final Fixture f = new Fixture(trace);
    static final class Fixture extends ZoneSourceIntegrationTest {
        final Trace trace;
        Fixture(Trace t) {
            trace = t;
        }
        @Override
        HikariDataSource createPool(HikariConfig config) {
            return new TracingPool(config, trace);
        }
    }
    void start() throws Exception {
        f.fixture();
    }
    @Override
    public void close() {
        trace.reset();
        f.stopPool();
    }
    ZoneSourceService service(boolean enabled, ZoneSourceCatalog catalog) {
        return new ZoneSourceService(new ZoneSourceSettings(enabled), f.db, catalog, f.users,
                new SourceIdentityProperties(true, false), new FarmVisualSettings(true), f.registry, f.routing,
                f.binding, f.coordinator);
    }
    ZoneSourceReader reader(ZoneSourceService service, Clock clock) {
        return new ZoneSourceReader(f.db, service, f.users, new MqttRoutingValidator("durian/+/sensors"),
                new IotLabProperties(), clock);
    }
    Map<String, Object> node(ZoneSourceIntegrationTest.Target t) {
        return ZoneSourceServiceTestAccess.map("contractVersion", "ZS-1", "operationId", UUID.randomUUID().toString(),
                "kind", "REGISTER_NODE", "providerId", "" + t.provider(), "nodeKind", "DEVICE", "externalId",
                "TEST-protocol-" + UUID.randomUUID(), "reason", "TEST-protocol");
    }
    Map<String, Object> disable(ZoneSourceIntegrationTest.Target t, long stream, long assignment, long version) {
        return ZoneSourceServiceTestAccess.map("contractVersion", "ZS-1", "operationId", UUID.randomUUID().toString(),
                "kind", "DISABLE", "zoneCode", t.code(), "sensorId", "" + t.sensor(), "oldStreamId", "" + stream,
                "oldAssignmentId", "" + assignment, "oldExpectedVersion", "" + version, "reason", "TEST-disable");
    }
    Map<String, Object> replace(ZoneSourceIntegrationTest.Target t, long old, long oldAssignment, long next) {
        var r = f.assign(t, next);
        r.putAll(ZoneSourceServiceTestAccess.map("kind", "REPLACE", "oldStreamId", "" + old, "oldAssignmentId",
                "" + oldAssignment, "oldExpectedVersion", "1"));
        return r;
    }
    User account(Role role, Long farm) {
        return new TransactionTemplate(f.manager).execute(tx -> {
            var u = new User();
            u.setEmail("test-protocol-" + UUID.randomUUID() + "@example.invalid");
            u.setPasswordHash("TEST-only");
            u.setRole(role);
            if (farm != null) {
                u.setFarm(f.em.find(Farm.class, farm));
            }
            f.em.persist(u);
            f.em.flush();
            return u;
        });
    }
    CurrentUserContext.Scope identity(User user) {
        return f.users.withIdentity(new CurrentUserContext.Identity(user.getEmail(), user.getRole(),
                user.getRole() == Role.OWNER ? user.getFarm().getId() : null, false));
    }
    String state() {
        var bits = new ArrayList<String>();
        for (String table : List.of("source_provider", "source_node", "source_stream", "source_assignment",
                "iotlab_stream_mapping", "iotlab_mapping_progress", "sensor_reading")) {
            bits.add("'" + table + "',(SELECT coalesce(jsonb_agg(to_jsonb(t) ORDER BY to_jsonb(t)::text),'[]') FROM "
                    + f.app + "." + table + " t)");
        }
        bits.add("'receipts',(SELECT coalesce(jsonb_agg(to_jsonb(t) ORDER BY to_jsonb(t)::text),'[]') FROM "
                + f.privateSchema + ".operation t)");
        return f.root.queryForObject("SELECT jsonb_build_object(" + String.join(",", bits) + ")::text", String.class);
    }
    record Iot(long stream, long mapping, long assignment) {
    }
    Iot unboundIot(ZoneSourceIntegrationTest.Target t) {
        return unboundIot(t, SensorType.TEMPERATURE, "C", null);
    }
    Iot unboundIot(ZoneSourceIntegrationTest.Target t, SensorType type, String unit, Long externalSensor) {
        long[] ids = new TransactionTemplate(f.manager).execute(tx -> {
            var p = new SourceProvider();
            p.setCode("TEST-IOT-" + UUID.randomUUID());
            p.setAdapterKind("IOTLAB_HTTP");
            p.setConfigRef("legacy-iotlab");
            p.setCreatedAt(f.clock.instant());
            f.em.persist(p);
            f.em.flush();
            var n = new SourceNode();
            n.setProviderId(p.getId());
            n.setKind("STATION");
            n.setExternalId("101");
            n.setCreatedAt(f.clock.instant());
            f.em.persist(n);
            f.em.flush();
            var s = new SourceStream();
            s.setProviderId(p.getId());
            s.setNodeId(n.getId());
            s.setExternalNamespace("NODE:" + n.getId());
            s.setExternalId("" + RAW_STREAM.incrementAndGet());
            s.setSensorType(type);
            s.setCreatedAt(f.clock.instant());
            f.em.persist(s);
            var m = new IotLabStreamMapping();
            m.setStationId(101L);
            m.setStreamId(Long.parseLong(s.getExternalId()));
            m.setZone(f.em.find(Zone.class, t.zone()));
            m.setSensorType(type);
            m.setExpectedUnit(unit);
            m.setExpectedSensorId(externalSensor);
            m.setEnabled(false);
            m.setPendingFrom(Instant.parse("2026-11-01T00:00:00Z"));
            m.setPendingTo(Instant.parse("2026-11-02T00:00:00Z"));
            m.setPendingEnd(Instant.parse("2026-11-03T00:00:00Z"));
            f.em.persist(m);
            f.em.flush();
            var g = IotLabMappingProgress.fresh(m.getId());
            g.setBlockedSince(f.clock.instant());
            g.setConsecutiveFailures(3);
            g.setEmptyRuns(4);
            g.setFailureSignature("TEST-blocked");
            f.em.persist(g);
            f.em.flush();
            return new long[]{s.getId(), m.getId(), m.getVersion()};
        });
        return new Iot(ids[0], ids[1], 0);
    }
    Iot iot(ZoneSourceIntegrationTest.Target t, boolean enabled) {
        var i = unboundIot(t);
        long version = f.root.queryForObject("SELECT version FROM " + f.app + ".iotlab_stream_mapping WHERE id=?",
                Long.class, i.mapping());
        var r = f.assign(t, i.stream());
        r.putAll(ZoneSourceServiceTestAccess.map("mqttTopic", null, "mappingId", "" + i.mapping(),
                "expectedMappingVersion", "" + version, "bindIfUnbound", true, "reactivatePolling", enabled));
        try (var actor = f.admin()) {
            f.service.command(f.command(r));
        }
        return new Iot(i.stream(), i.mapping(), f.assignment(i.stream()));
    }
    void save(String name) throws Exception {
        var root = Path.of("target/zone-source-protocol-traces");
        Files.createDirectories(root);
        Files.writeString(root.resolve(name.replaceAll("[^A-Za-z0-9._-]", "_") + "-" + UUID.randomUUID() + ".json"),
                ZoneSourceCodecTestAccess.JSON.writerWithDefaultPrettyPrinter().writeValueAsString(trace.events));
    }
    static final class Trace {
        final List<Map<String, Object>> events = Collections.synchronizedList(new ArrayList<>());
        volatile boolean active;
        volatile long statementDelayMillis;
        volatile Predicate<String> failAfter;
        volatile Predicate<String> holdAfter;
        final AtomicBoolean fault = new AtomicBoolean(), hold = new AtomicBoolean(), lostCommit = new AtomicBoolean();
        final AtomicBoolean holdCommit = new AtomicBoolean();
        volatile CountDownLatch reached = new CountDownLatch(1), release = new CountDownLatch(1);
        volatile int heldPid;
        void reset() {
            release.countDown();
            active = false;
            statementDelayMillis = 0;
            failAfter = null;
            holdAfter = null;
            fault.set(false);
            hold.set(false);
            lostCommit.set(false);
            holdCommit.set(false);
            events.clear();
            reached = new CountDownLatch(1);
            release = new CountDownLatch(1);
            heldPid = 0;
        }
        void begin() {
            reset();
            active = true;
        }
        void after(String sql, int pid) throws SQLException {
            if (active && statementDelayMillis > 0) {
                try {
                    Thread.sleep(statementDelayMillis);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new SQLException("TEST_LATENCY_INTERRUPTED", "XX005");
                }
            }
            if (holdAfter != null && holdAfter.test(sql) && hold.compareAndSet(false, true)) {
                heldPid = pid;
                reached.countDown();
                try {
                    if (!release.await(4, TimeUnit.SECONDS)) {
                        throw new SQLException("TEST_HOLD_TIMEOUT", "XX002");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new SQLException("TEST_INTERRUPTED", "XX003");
                }
            }
            if (failAfter != null && failAfter.test(sql) && fault.compareAndSet(false, true)) {
                throw new SQLException("TEST_AFTER_WRITE", "XX001");
            }
        }
        void event(String sql, int pid, Map<Integer, Object> params) {
            if (active) {
                events.add(Map.of("thread", Thread.currentThread().getName(), "pid", pid, "sql", sql,
                        "numericParameters", new TreeMap<>(params)));
            }
        }
    }
    static final class TracingPool extends HikariDataSource {
        final Trace trace;
        TracingPool(HikariConfig c, Trace t) {
            super(c);
            trace = t;
        }
        @Override
        public Connection getConnection() throws SQLException {
            var real = super.getConnection();
            int pid = real.unwrap(PGConnection.class).getBackendPID();
            return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                    new Class<?>[]{Connection.class}, (p, m, args) -> {
                        try {
                            if (m.getName().equals("commit")) {
                                if (!real.isReadOnly() && trace.holdCommit.compareAndSet(true, false)) {
                                    trace.heldPid = pid;
                                    trace.reached.countDown();
                                    if (!trace.release.await(4, TimeUnit.SECONDS)) {
                                        throw new SQLException("TEST_COMMIT_HOLD_TIMEOUT", "XX004");
                                    }
                                }
                                boolean lose = trace.lostCommit.get() && !real.isReadOnly();
                                Object result = m.invoke(real, args);
                                trace.event("COMMIT", pid, Map.of());
                                if (lose && trace.lostCommit.compareAndSet(true, false)) {
                                    real.abort(Runnable::run);
                                    throw new SQLException("TEST_LOST_COMMIT_ACK", "08006");
                                }
                                return result;
                            }
                            Object value = m.invoke(real, args);
                            if (value instanceof Statement statement && (m.getName().equals("prepareStatement")
                                    || m.getName().equals("createStatement"))) {
                                String prepared = args != null && args.length > 0 && args[0] instanceof String s
                                        ? s
                                        : null;
                                var binds = new TreeMap<Integer, Object>();
                                Class<?> api = statement instanceof PreparedStatement
                                        ? PreparedStatement.class
                                        : Statement.class;
                                return Proxy.newProxyInstance(Statement.class.getClassLoader(), new Class<?>[]{api},
                                        (sp, sm, sa) -> {
                                            try {
                                                if (sm.getName().startsWith("set") && sa != null && sa.length >= 2
                                                        && sa[0] instanceof Integer index
                                                        && (sa[1] instanceof Number || sa[1] instanceof Boolean)) {
                                                    binds.put(index, sa[1]);
                                                }
                                                if (sm.getName().startsWith("execute")) {
                                                    String sql = prepared != null
                                                            ? prepared
                                                            : sa != null && sa.length > 0 && sa[0] instanceof String s
                                                                    ? s
                                                                    : "";
                                                    sql = sql.replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
                                                    trace.event(sql, pid, binds);
                                                    Object result = sm.invoke(statement, sa);
                                                    trace.after(sql, pid);
                                                    return result;
                                                }
                                                return sm.invoke(statement, sa);
                                            } catch (InvocationTargetException e) {
                                                if (trace.active && e.getCause() instanceof SQLException failure) {
                                                    trace.events.add(Map.of("pid", pid, "sqlState",
                                                            String.valueOf(failure.getSQLState()), "event",
                                                            "SQL_FAILURE"));
                                                }
                                                throw e.getCause();
                                            }
                                        });
                            }
                            return value;
                        } catch (InvocationTargetException e) {
                            throw e.getCause();
                        }
                    });
        }
    }
}
