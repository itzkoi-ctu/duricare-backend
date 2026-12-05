package ctu.project.duricare.telemetry.source;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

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
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.exception.SourceIdentityException;
import ctu.project.duricare.telemetry.source.exception.ZoneSourceFailure;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;
import ctu.project.duricare.telemetry.source.service.IdempotentReadingWriter;
import ctu.project.duricare.telemetry.source.service.ZoneSourceService;
import ctu.project.duricare.telemetry.source.service.ZoneSourceServiceTestAccess;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** PostgreSQL transaction rollback/fence/recovery. Faults are confined to test JDBC proxy. */
@IsolatedDatabaseTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ZoneSourceProtocolRecoveryTest {
    ZoneSourceProtocolSupport s;
    ZoneSourceProtocolSupport.Fixture f;
    @BeforeAll
    void start() throws Exception {
        s = new ZoneSourceProtocolSupport();
        s.start();
        f = s.f;
    }
    @AfterAll
    void stop() {
        if (s != null) {
            s.close();
        }
    }
    @BeforeEach
    void reset() {
        s.trace.reset();
    }
    @AfterEach
    void evidence(TestInfo info) throws Exception {
        s.save(info.getDisplayName());
        s.trace.reset();
    }
    @ParameterizedTest
    @ValueSource(strings = {"close", "open", "receipt", "projection", "binding"})
    void failureAfterRealWriteRollsBackEverything(String stage) {
        var t = f.target();
        Map<String, Object> request;
        if (stage.equals("projection")) {
            var i = s.iot(t, true);
            long mver = f.root.queryForObject("SELECT version FROM " + f.app + ".iotlab_stream_mapping WHERE id=?",
                    Long.class, i.mapping());
            request = f.assign(t, i.stream());
            request.putAll(ZoneSourceServiceTestAccess.map("mqttTopic", null, "mappingId", "" + i.mapping(),
                    "expectedMappingVersion", "" + mver, "bindIfUnbound", false, "newExpectedVersion", "1",
                    "expectedCurrentState", "OPEN", "expectedCurrentAssignmentId", "" + i.assignment(),
                    "expectedExternalSensorId", null, "reactivatePolling", false, "reason", "TEST-reconfigure",
                    "expectedUnit", null));
            // Keep mapping request attestation exact; projection is exercised by explicit reactivation of a disabled bound mapping.
            try (var a = f.admin()) {
                f.service.command(f.command(s.disable(t, i.stream(), i.assignment(), 1)));
            }
            mver = f.root.queryForObject("SELECT version FROM " + f.app + ".iotlab_stream_mapping WHERE id=?",
                    Long.class, i.mapping());
            request = f.assign(t, i.stream());
            request.putAll(ZoneSourceServiceTestAccess.map("mqttTopic", null, "mappingId", "" + i.mapping(),
                    "expectedMappingVersion", "" + mver, "bindIfUnbound", false, "newExpectedVersion", "1",
                    "expectedCurrentState", "CLOSED", "expectedCurrentAssignmentId", "" + i.assignment(),
                    "reactivatePolling", true));
        } else if (stage.equals("binding")) {
            var i = s.unboundIot(t);
            long mver = f.root.queryForObject("SELECT version FROM " + f.app + ".iotlab_stream_mapping WHERE id=?",
                    Long.class, i.mapping());
            request = f.assign(t, i.stream());
            request.putAll(ZoneSourceServiceTestAccess.map("mqttTopic", null, "mappingId", "" + i.mapping(),
                    "expectedMappingVersion", "" + mver, "bindIfUnbound", true, "reactivatePolling", false));
        } else {
            try (var a = f.admin()) {
                f.service.command(f.command(f.assign(t, t.stream())));
            }
            long id = f.assignment(t.stream());
            long next = f.second(t, true);
            request = s.replace(t, t.stream(), id, next);
        }
        String before = s.state();
        var c = f.command(request);
        s.trace.begin();
        s.trace.failAfter = sql -> switch (stage) {
            case "close" -> sql.startsWith("update ") && sql.contains("source_assignment");
            case "open" -> sql.startsWith("insert ") && sql.contains("source_assignment");
            case "receipt" -> sql.startsWith("insert ") && sql.contains(f.privateSchema + ".operation");
            default -> sql.startsWith("update ") && sql.contains("iotlab_stream_mapping");
        };
        try (var a = f.admin()) {
            assertThatThrownBy(() -> f.service.command(c)).isInstanceOf(ZoneSourceFailure.class);
        }
        assertThat(s.trace.fault.get()).as("failure injected after actual " + stage + " SQL").isTrue();
        s.trace.failAfter = null;
        assertThat(s.state()).isEqualTo(before);
        try (var a = f.admin()) {
            assertThatThrownBy(() -> f.service.operation(c.operationId())).isInstanceOf(ZoneSourceFailure.class)
                    .extracting("code").isEqualTo("ZS_OPERATION_NOT_FOUND");
            assertThat(f.service.command(c).replayed()).isFalse();
            assertThat(f.service.command(c).replayed()).isTrue();
        }
    }
    @Test
    void lostCommitAcknowledgementRecoversCommittedResultWithoutDuplicate() {
        var t = f.target();
        var c = f.command(s.node(t));
        long rows = f.root.queryForObject("SELECT count(*) FROM " + f.app + ".source_node", Long.class);
        s.trace.begin();
        s.trace.lostCommit.set(true);
        try (var a = f.admin()) {
            assertThatThrownBy(() -> f.service.command(c)).isInstanceOf(ZoneSourceFailure.class).extracting("code")
                    .isEqualTo("ZS_STORE_UNAVAILABLE");
            assertThat(s.trace.lostCommit.get()).isFalse();
            assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app + ".source_node", Long.class))
                    .isEqualTo(rows + 1);
            assertThat(f.service.operation(c.operationId())).containsEntry("resultSemantics", "HISTORICAL_APPLIED");
            assertThat(f.service.command(c).replayed()).isTrue();
            assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app + ".source_node", Long.class))
                    .isEqualTo(rows + 1);
        }
    }
    @Test
    void terminatedOwnBackendRollsBackAndRetainsSameRecoveryIdentity() throws Exception {
        var t = f.target();
        var c = f.command(f.assign(t, t.stream()));
        String before = s.state();
        s.trace.begin();
        s.trace.holdAfter = sql -> sql.contains(f.app + ".sensor ") && sql.contains("for no key update");
        var pool = Executors.newSingleThreadExecutor();
        try {
            var future = pool.submit(() -> {
                try (var a = f.admin()) {
                    try {
                        f.service.command(c);
                        return "SUCCESS";
                    } catch (ZoneSourceFailure e) {
                        return e.code();
                    }
                }
            });
            assertThat(s.trace.reached.await(5, TimeUnit.SECONDS)).isTrue();
            int pid = s.trace.heldPid;
            assertThat(f.root.queryForObject(
                    "SELECT count(*) FROM pg_stat_activity WHERE pid=? AND datname=current_database() AND usename=?",
                    Long.class, pid, System.getenv("IOTLAB_TEST_DB_USERNAME"))).isEqualTo(1);
            assertThat(f.root.queryForObject("SELECT pg_terminate_backend(?)", Boolean.class, pid)).isTrue();
            s.trace.release.countDown();
            assertThat(future.get(5, TimeUnit.SECONDS)).isEqualTo("ZS_STORE_UNAVAILABLE");
            s.trace.holdAfter = null;
            assertThat(s.state()).isEqualTo(before);
            try (var a = f.admin()) {
                assertThatThrownBy(() -> f.service.operation(c.operationId())).isInstanceOf(ZoneSourceFailure.class)
                        .extracting("code").isEqualTo("ZS_OPERATION_NOT_FOUND");
                assertThat(f.service.command(c).replayed()).isFalse();
            }
        } finally {
            s.trace.release.countDown();
            pool.shutdownNow();
        }
    }
    @Test
    void actualDeadlockIsBoundedAndDoesNotLeaveReceiptOrSessionLock() throws Exception {
        var t = f.target();
        var c = f.command(f.assign(t, t.stream()));
        String before = s.state();
        s.trace.begin();
        f.root.execute("GRANT SET ON PARAMETER deadlock_timeout TO " + f.role);
        var pool = Executors.newSingleThreadExecutor();
        try (var holder = TestDatabaseGuard.connection()) {
            holder.setAutoCommit(false);
            try (var st = holder.createStatement()) {
                st.execute("SET LOCAL deadlock_timeout='5s'; SET LOCAL lock_timeout='5s'");
                st.execute("SELECT id FROM " + f.app + ".sensor WHERE id=" + t.sensor() + " FOR NO KEY UPDATE");
            }
            var future = pool.submit(() -> {
                try (var a = f.admin()) {
                    try {
                        return f.db.transaction(false, () -> {
                            f.db.jdbc().execute("SET LOCAL deadlock_timeout='100ms'");
                            f.service.command(c);
                            return "SUCCESS";
                        });
                    } catch (ZoneSourceFailure e) {
                        return e.code();
                    }
                }
            });
            f.awaitDatabaseLock(f.app + ".sensor");
            try (var st = holder.createStatement()) {
                st.execute("SELECT id FROM " + f.app + ".source_stream WHERE id=" + t.stream() + " FOR UPDATE");
            }
            assertThat(future.get(5, TimeUnit.SECONDS)).isEqualTo("ZS_STORE_UNAVAILABLE");
            holder.rollback();
            assertThat(s.trace.events.stream().anyMatch(e -> "40P01".equals(e.get("sqlState"))))
                    .as("actual PostgreSQL deadlock, not a timeout substitute").isTrue();
            assertThat(s.state()).isEqualTo(before);
            try (var a = f.admin()) {
                assertThatThrownBy(() -> f.service.operation(c.operationId())).isInstanceOf(ZoneSourceFailure.class)
                        .extracting("code").isEqualTo("ZS_OPERATION_NOT_FOUND");
                assertThat(f.service.command(c).replayed()).isFalse();
            }
        } finally {
            pool.shutdownNow();
            f.root.execute("REVOKE SET ON PARAMETER deadlock_timeout FROM " + f.role);
        }
    }
    @Test
    void newDisableFencesOldIotlabWriterAndPreservesOriginalObservation() {
        var t = f.target();
        var i = s.iot(t, true);
        long version = f.root.queryForObject("SELECT version FROM " + f.app + ".iotlab_stream_mapping WHERE id=?",
                Long.class, i.mapping());
        var schema = new SourceSchemaCheck(f.db.jdbc(), Objects.requireNonNull(f.factory.getObject()));
        var writer = f
                .proxy(new IdempotentReadingWriter(f.db.jdbc(), schema, new SourceIdentityProperties(true, false)));
        var now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        String event = "TEST-event-" + UUID.randomUUID();
        var row = new IdempotentReadingWriter.Acquisition(i.stream(), i.assignment(), t.sensor(), "IOTLAB", event, 27,
                now.minusSeconds(86400), now, now, UUID.randomUUID(), "PROVIDER_RESULT_TIME", "PROVIDER_AUTH", "C",
                i.mapping(), version);
        var original = writer.write(row);
        String history = f.root.queryForObject(
                "SELECT to_jsonb(r)::text FROM " + f.app + ".sensor_reading r WHERE id=?", String.class,
                original.readingId());
        try (var a = f.admin()) {
            f.service.command(f.command(s.disable(t, i.stream(), i.assignment(), 1)));
        }
        var stale = new IdempotentReadingWriter.Acquisition(i.stream(), i.assignment(), t.sensor(), "IOTLAB",
                event + "-new", 27, row.recordAt(), now, now, UUID.randomUUID(), "PROVIDER_RESULT_TIME",
                "PROVIDER_AUTH", "C", i.mapping(), version);
        assertThatThrownBy(() -> writer.write(stale)).isInstanceOf(SourceIdentityException.class)
                .hasMessageContaining("SOURCE_STALE_MAPPING");
        assertThat(writer.write(row).readingId()).isEqualTo(original.readingId());
        assertThat(writer.write(row).inserted()).isFalse();
        assertThat(f.root.queryForObject("SELECT to_jsonb(r)::text FROM " + f.app + ".sensor_reading r WHERE id=?",
                String.class, original.readingId())).isEqualTo(history);
        assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app + ".sensor_reading WHERE sensor_id=?",
                Long.class, t.sensor())).isEqualTo(1);
    }
    @ParameterizedTest
    @ValueSource(strings = {"open", "receipt", "deferred"})
    void waitingContenderSeesRollbackNotStaleUncommittedMembership(String point) throws Exception {
        var t = f.target();
        long next = f.second(t, true);
        var first = f.command(f.assign(t, t.stream()));
        var second = f.command(f.assign(t, next));
        var pool = Executors.newFixedThreadPool(2);
        if (point.equals("deferred")) {
            f.root.execute("CREATE FUNCTION " + f.app
                    + ".test_waiter_deferred() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.source_stream_id="
                    + t.stream() + " THEN RAISE EXCEPTION 'TEST_DEFERRED'; END IF; RETURN NEW; END $$");
            f.root.execute("CREATE CONSTRAINT TRIGGER test_waiter_deferred AFTER INSERT ON " + f.app
                    + ".source_assignment DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION " + f.app
                    + ".test_waiter_deferred()");
        }
        s.trace.begin();
        if (point.equals("deferred")) {
            s.trace.holdCommit.set(true);
        } else {
            s.trace.holdAfter = sql -> Thread.currentThread().getName().equals("rollback-holder")
                    && sql.startsWith("insert ")
                    && sql.contains(point.equals("open") ? "source_assignment" : f.privateSchema + ".operation");
            s.trace.failAfter = s.trace.holdAfter;
        }
        try {
            var failing = pool.submit(() -> {
                Thread.currentThread().setName("rollback-holder");
                try (var a = f.admin()) {
                    try {
                        f.service.command(first);
                        return "SUCCESS";
                    } catch (ZoneSourceFailure e) {
                        return e.code();
                    }
                }
            });
            assertThat(s.trace.reached.await(5, TimeUnit.SECONDS)).isTrue();
            var waiting = pool.submit(() -> {
                try (var a = f.admin()) {
                    return f.service.command(second);
                }
            });
            f.awaitDatabaseLock(f.app + ".sensor");
            s.trace.release.countDown();
            assertThat(failing.get(5, TimeUnit.SECONDS)).isEqualTo("ZS_STORE_UNAVAILABLE");
            assertThat(waiting.get(5, TimeUnit.SECONDS).replayed()).isFalse();
            assertThat(f.assignment(next)).isPositive();
            assertThat(f.root.queryForObject(
                    "SELECT count(*) FROM " + f.app + ".source_assignment WHERE source_stream_id=?", Long.class,
                    t.stream())).isZero();
            try (var a = f.admin()) {
                assertThatThrownBy(() -> f.service.operation(first.operationId())).isInstanceOf(ZoneSourceFailure.class)
                        .extracting("code").isEqualTo("ZS_OPERATION_NOT_FOUND");
            }
        } finally {
            s.trace.release.countDown();
            pool.shutdownNow();
            if (point.equals("deferred")) {
                f.root.execute("DROP TRIGGER test_waiter_deferred ON " + f.app + ".source_assignment");
                f.root.execute("DROP FUNCTION " + f.app + ".test_waiter_deferred()");
            }
        }
    }
}
