package ctu.project.duricare.telemetry.source;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.regex.Pattern;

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
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.telemetry.source.dto.SourceDtos;
import ctu.project.duricare.telemetry.source.exception.SourceIdentityException;
import ctu.project.duricare.telemetry.source.exception.ZoneSourceFailure;
import ctu.project.duricare.telemetry.source.service.ZoneSourceService;
import ctu.project.duricare.telemetry.source.service.ZoneSourceServiceTestAccess;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.filter;

@IsolatedDatabaseTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ZoneSourceProtocolConcurrencyTest {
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
    record Locked(String table, long id, String mode, int pid) {
    }
    List<Locked> locks() {
        var tables = List.of("source_stream", "source_provider", "source_node", "zone", "sensor",
                "iotlab_stream_mapping");
        var result = new ArrayList<Locked>();
        var seen = new HashSet<String>();
        for (var row : s.trace.events) {
            String sql = (String) row.get("sql");
            if (sql == null || !sql.startsWith("select ")
                    || !sql.matches("(?s).*for (?:no key update|update|share|key share).*")) {
                continue;
            }
            String table = tables.stream().filter(t -> Pattern
                    .compile("\\bfrom\\s+\\\"?" + f.app + "\\\"?\\.\\\"?" + t + "\\\"?\\b").matcher(sql).find())
                    .findFirst().orElse(null);
            if (table == null) {
                continue;
            }
            @SuppressWarnings("unchecked")
            var params = (Map<Integer, Object>) row.get("numericParameters");
            Object value = params.get(1);
            assertThat(value).as(sql).isInstanceOf(Number.class);
            long id = ((Number) value).longValue();
            String mode = sql.contains("for no key update")
                    ? "NO KEY UPDATE"
                    : sql.contains("for key share") ? "KEY SHARE" : sql.contains("for share") ? "SHARE" : "UPDATE";
            if (seen.add(table + ":" + id)) {
                result.add(new Locked(table, id, mode, ((Number) row.get("pid")).intValue()));
            }
        }
        return result;
    }
    void assertCompleteOrder(boolean node, boolean mapping) {
        var ordered = List.of("source_stream", "source_provider", "source_node", "zone", "sensor",
                "iotlab_stream_mapping");
        var locked = locks();
        assertThat(locked).isNotEmpty();
        int prior = -1;
        long previous = 0;
        for (var l : locked) {
            int rank = ordered.indexOf(l.table());
            assertThat(rank).as(l.toString()).isGreaterThanOrEqualTo(prior);
            if (rank == prior) {
                assertThat(l.id()).isGreaterThan(previous);
            } else {
                previous = 0;
            }
            prior = rank;
            previous = l.id();
            if (l.table().equals("sensor")) {
                assertThat(l.mode()).isEqualTo("NO KEY UPDATE");
            }
        }
        assertThat(locked.stream().map(Locked::table)).contains("source_stream", "source_provider", "zone", "sensor");
        if (node) {
            assertThat(locked.stream().map(Locked::table)).contains("source_node");
        }
        if (mapping) {
            assertThat(locked.stream().map(Locked::table)).contains("iotlab_stream_mapping");
        }
        var pids = locked.stream().map(Locked::pid).distinct().toList();
        assertThat(pids).hasSize(1);
        assertThat(s.trace.events.stream().filter(e -> {
            String sql = (String) e.get("sql");
            return sql != null && (sql.startsWith("insert ") || sql.startsWith("update "));
        }).map(e -> ((Number) e.get("pid")).intValue()).distinct()).allMatch(pids::contains);
    }
    @ParameterizedTest
    @ValueSource(strings = {"new-assign", "legacy-assign", "new-noop", "legacy-noop", "new-configure",
            "legacy-configure", "new-disable", "legacy-disable", "legacy-bind", "new-bind"})
    void everyParticipatingPathUsesDirectSensorExclusionAndPrimaryConnection(String action) {
        var t = f.target();
        boolean bind = action.endsWith("bind");
        ZoneSourceProtocolSupport.Iot i = null;
        if (bind) {
            i = s.unboundIot(t);
            if (action.equals("legacy-bind")) {
                try (var a = f.admin()) {
                    f.routing.assign(i.stream(), new SourceDtos.AssignmentRequest(t.sensor(), 0L, "C", null, null,
                            "TEST-before-bind", false));
                }
            }
        } else if (!action.endsWith("assign")) {
            try (var a = f.admin()) {
                f.service.command(f.command(f.assign(t, t.stream())));
            }
        }
        s.trace.begin();
        try (var a = f.admin()) {
            if (action.equals("new-bind")) {
                long v = f.root.queryForObject("SELECT version FROM " + f.app + ".iotlab_stream_mapping WHERE id=?",
                        Long.class, i.mapping());
                var r = f.assign(t, i.stream());
                r.putAll(ZoneSourceServiceTestAccess.map("mqttTopic", null, "mappingId", "" + i.mapping(),
                        "expectedMappingVersion", "" + v, "bindIfUnbound", true));
                f.service.command(f.command(r));
            } else if (action.equals("legacy-bind")) {
                long v = f.root.queryForObject("SELECT version FROM " + f.app + ".iotlab_stream_mapping WHERE id=?",
                        Long.class, i.mapping());
                f.binding.bind(i.mapping(), i.stream(), v);
            } else if (action.endsWith("disable")) {
                long id = f.assignment(t.stream());
                if (action.startsWith("new")) {
                    f.service.command(f.command(s.disable(t, t.stream(), id, 1)));
                } else {
                    f.routing.disable(t.stream(), 1);
                }
            } else {
                boolean initial = action.endsWith("assign"), configure = action.endsWith("configure");
                var r = f.assign(t, t.stream());
                if (!initial) {
                    r.putAll(ZoneSourceServiceTestAccess.map("newExpectedVersion", "1", "expectedCurrentState", "OPEN",
                            "expectedCurrentAssignmentId", "" + f.assignment(t.stream())));
                }
                if (configure) {
                    r.put("expectedUnit", null);
                }
                if (action.startsWith("new")) {
                    f.service.command(f.command(r));
                } else {
                    f.routing.assign(t.stream(), new SourceDtos.AssignmentRequest(t.sensor(), initial ? 0L : 1L,
                            configure ? null : "C", null, "durian/" + t.code() + "/sensors", "TEST-legacy", false));
                }
            }
        }
        assertCompleteOrder(bind, bind);
    }
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void previousAndRequestedSensorLocksAreSortedNotCallerOrdered(boolean reverse) {
        var a = f.target();
        var b = f.target();
        var old = reverse ? b : a;
        var target = reverse ? a : b;
        var i = s.iot(old, false);
        s.trace.begin();
        try (var actor = f.admin()) {
            f.routing.assign(i.stream(), new SourceDtos.AssignmentRequest(target.sensor(), 1L, "C", null, null,
                    "TEST-advanced-handoff", false));
        }
        assertCompleteOrder(true, true);
        assertThat(locks().stream().filter(l -> l.table().equals("sensor")).map(Locked::id))
                .containsExactly(Math.min(a.sensor(), b.sensor()), Math.max(a.sensor(), b.sensor()));
    }
    String result(Supplier<?> work) {
        try {
            work.get();
            return "SUCCESS";
        } catch (ZoneSourceFailure e) {
            return e.code();
        } catch (SourceIdentityException e) {
            return e.getReason();
        }
    }
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void twoAdminsSameStreamInitialTokensOneCommitNoLosingReceipt(boolean reverse) throws Exception {
        var t = f.target();
        var other = s.account(Role.ADMIN, null);
        var first = f.assign(t, t.stream());
        var second = f.assign(t, t.stream());
        first.put("reason", reverse ? "B" : "A");
        second.put("reason", reverse ? "A" : "B");
        var c1 = f.command(first);
        var c2 = f.command(second);
        var pool = Executors.newFixedThreadPool(2);
        var held = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try {
            var winner = pool.submit(() -> {
                try (var actor = s.identity(other)) {
                    return new TransactionTemplate(f.manager).execute(tx -> {
                        var r = f.service.command(c1);
                        held.countDown();
                        try {
                            release.await(3, TimeUnit.SECONDS);
                        } catch (InterruptedException e) {
                            throw new IllegalStateException(e);
                        }
                        return r;
                    });
                }
            });
            assertThat(held.await(5, TimeUnit.SECONDS)).isTrue();
            var loser = pool.submit(() -> {
                try (var actor = f.admin()) {
                    return result(() -> f.service.command(c2));
                }
            });
            f.awaitDatabaseLock(f.app + ".source_stream");
            assertThat(loser.isDone()).isFalse();
            release.countDown();
            assertThat(winner.get(5, TimeUnit.SECONDS).replayed()).isFalse();
            assertThat(loser.get(5, TimeUnit.SECONDS)).isEqualTo("ZS_ASSIGNMENT_CONFLICT");
            try (var actor = f.admin()) {
                assertThatThrownBy(() -> f.service.operation(c2.operationId())).isInstanceOf(ZoneSourceFailure.class)
                        .extracting("code").isEqualTo("ZS_OPERATION_NOT_FOUND");
            }
            assertThat(f.root.queryForObject(
                    "SELECT count(*) FROM " + f.app + ".source_assignment WHERE source_stream_id=?", Long.class,
                    t.stream())).isEqualTo(1);
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void replaceAndDisableBothWinnerOrdersHaveNoHalfState(boolean disableFirst) throws Exception {
        var t = f.target();
        long next = f.second(t, true);
        try (var a = f.admin()) {
            f.service.command(f.command(f.assign(t, t.stream())));
        }
        long id = f.assignment(t.stream());
        var replace = f.command(s.replace(t, t.stream(), id, next));
        var disable = f.command(s.disable(t, t.stream(), id, 1));
        var first = disableFirst ? disable : replace;
        var second = disableFirst ? replace : disable;
        var actor2 = s.account(Role.ADMIN, null);
        var pool = Executors.newFixedThreadPool(2);
        var held = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try {
            var winner = pool.submit(() -> {
                try (var a = f.admin()) {
                    return new TransactionTemplate(f.manager).execute(tx -> {
                        var r = f.service.command(first);
                        held.countDown();
                        try {
                            release.await(3, TimeUnit.SECONDS);
                        } catch (InterruptedException e) {
                            throw new IllegalStateException(e);
                        }
                        return r;
                    });
                }
            });
            assertThat(held.await(5, TimeUnit.SECONDS)).isTrue();
            var loser = pool.submit(() -> {
                try (var a = s.identity(actor2)) {
                    return result(() -> f.service.command(second));
                }
            });
            f.awaitDatabaseLock(f.app + ".source_stream");
            release.countDown();
            winner.get(5, TimeUnit.SECONDS);
            assertThat(loser.get(5, TimeUnit.SECONDS)).isEqualTo("ZS_ASSIGNMENT_CONFLICT");
            assertThat(f.root.queryForObject(
                    "SELECT count(*) FROM " + f.app + ".source_assignment WHERE sensor_id=? AND effective_to IS NULL",
                    Long.class, t.sensor())).isEqualTo(disableFirst ? 0 : 1);
            assertThat(f.root.queryForObject(
                    "SELECT count(*) FROM " + f.app + ".source_assignment WHERE source_stream_id=?", Long.class, next))
                    .isEqualTo(disableFirst ? 0 : 1);
            try (var a = s.identity(actor2)) {
                assertThatThrownBy(() -> f.service.operation(second.operationId()))
                        .isInstanceOf(ZoneSourceFailure.class).extracting("code").isEqualTo("ZS_OPERATION_NOT_FOUND");
            }
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }
    @Test
    void replacementLeavesSupportedUnselectedIotlabChannelAndAllProgressUnchanged() {
        var t = f.target();
        var independent = s.iot(t, true);
        try (var a = f.admin()) {
            f.service.command(f.command(f.assign(t, t.stream())));
            long old = f.assignment(t.stream()), next = f.second(t, true);
            String mapping = f.root.queryForObject(
                    "SELECT to_jsonb(m)::text FROM " + f.app + ".iotlab_stream_mapping m WHERE id=?", String.class,
                    independent.mapping());
            String progress = f.root.queryForObject(
                    "SELECT to_jsonb(p)::text FROM " + f.app + ".iotlab_mapping_progress p WHERE mapping_id=?",
                    String.class, independent.mapping());
            f.service.command(f.command(s.replace(t, t.stream(), old, next)));
            assertThat(f.assignment(independent.stream())).isEqualTo(independent.assignment());
            assertThat(f.root.queryForObject(
                    "SELECT to_jsonb(m)::text FROM " + f.app + ".iotlab_stream_mapping m WHERE id=?", String.class,
                    independent.mapping())).isEqualTo(mapping);
            assertThat(f.root.queryForObject(
                    "SELECT to_jsonb(p)::text FROM " + f.app + ".iotlab_mapping_progress p WHERE mapping_id=?",
                    String.class, independent.mapping())).isEqualTo(progress);
            assertThat(
                    f.root.queryForObject(
                            "SELECT a.effective_to=b.effective_from FROM " + f.app + ".source_assignment a JOIN "
                                    + f.app + ".source_assignment b ON b.source_stream_id=? WHERE a.id=?",
                            Boolean.class, next, old))
                    .isTrue();
        }
    }
    @Test
    void multipleBoundIotlabChannelsAndMqttShareOneSensorWithoutGlobalQuota() {
        var t = f.target();
        var first = s.iot(t, true);
        var second = s.iot(t, true);
        try (var a = f.admin()) {
            f.service.command(f.command(f.assign(t, t.stream())));
            assertThat(f.root.queryForObject(
                    "SELECT count(*) FROM " + f.app + ".source_assignment WHERE sensor_id=? AND effective_to IS NULL",
                    Long.class, t.sensor())).isEqualTo(3);
            assertThat(f.assignment(first.stream())).isEqualTo(first.assignment());
            assertThat(f.assignment(second.stream())).isEqualTo(second.assignment());
        }
    }
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    void replacementVersusNewAndLegacyCompetitorBothHoldOrders(int variant) throws Exception {
        var t = f.target();
        long next = f.second(t, true), competitor = f.second(t, true);
        try (var a = f.admin()) {
            f.service.command(f.command(f.assign(t, t.stream())));
        }
        long old = f.assignment(t.stream());
        var replacing = f.command(s.replace(t, t.stream(), old, next));
        var competing = f.command(f.assign(t, competitor));
        boolean competitorFirst = variant >= 2, legacy = variant % 2 == 1;
        s.trace.begin();
        s.trace.holdAfter = sql -> Thread.currentThread().getName().equals(competitorFirst ? "competitor" : "replacer")
                && sql.contains(f.app + ".sensor ") && sql.contains("for no key update");
        var pool = Executors.newFixedThreadPool(2);
        Callable<String> compete = () -> {
            Thread.currentThread().setName("competitor");
            try (var a = f.admin()) {
                return result(() -> legacy
                        ? f.routing.assign(competitor,
                                new SourceDtos.AssignmentRequest(t.sensor(), 0L, "C", null,
                                        "durian/" + t.code() + "/sensors", "TEST-competitor", false))
                        : f.service.command(competing));
            }
        };
        Callable<String> replace = () -> {
            Thread.currentThread().setName("replacer");
            try (var a = f.admin()) {
                return result(() -> f.service.command(replacing));
            }
        };
        try {
            var first = pool.submit(competitorFirst ? compete : replace);
            assertThat(s.trace.reached.await(5, TimeUnit.SECONDS)).isTrue();
            var second = pool.submit(competitorFirst ? replace : compete);
            f.awaitDatabaseLock(f.app + ".sensor");
            s.trace.release.countDown();
            String a = first.get(5, TimeUnit.SECONDS), b = second.get(5, TimeUnit.SECONDS);
            assertThat(competitorFirst ? a : b).contains("MQTT_CHANNEL_AMBIGUOUS");
            assertThat(competitorFirst ? b : a).isEqualTo("SUCCESS");
            assertThat(f.assignment(next)).isPositive();
            assertThat(f.root.queryForObject(
                    "SELECT count(*) FROM " + f.app + ".source_assignment WHERE sensor_id=? AND effective_to IS NULL",
                    Long.class, t.sensor())).isEqualTo(1);
            assertThat(f.root.queryForObject(
                    "SELECT count(*) FROM " + f.app + ".source_assignment WHERE source_stream_id=?", Long.class,
                    competitor)).isZero();
        } finally {
            s.trace.release.countDown();
            pool.shutdownNow();
        }
    }
    @ParameterizedTest
    @ValueSource(strings = {"source_provider", "source_stream", "source_node"})
    void retirementCommittedWhileFormRequestWaitsPreventsNewAssignment(String table) throws Exception {
        var t = f.target();
        var i = table.equals("source_node") ? s.unboundIot(t) : null;
        long stream = i == null ? t.stream() : i.stream();
        long object = table.equals("source_provider")
                ? t.provider()
                : table.equals("source_stream")
                        ? stream
                        : f.root.queryForObject("SELECT node_id FROM " + f.app + ".source_stream WHERE id=?",
                                Long.class, stream);
        var data = f.assign(t, stream);
        if (i != null) {
            data.putAll(ZoneSourceServiceTestAccess.map("mqttTopic", null, "mappingId", "" + i.mapping(),
                    "expectedMappingVersion", "0", "bindIfUnbound", true));
        }
        var c = f.command(data);
        var pool = Executors.newSingleThreadExecutor();
        try (var holder = TestDatabaseGuard.connection()) {
            holder.setAutoCommit(false);
            try (var st = holder.createStatement()) {
                st.execute("UPDATE " + f.app + "." + table + " SET retired_at=clock_timestamp() WHERE id=" + object);
            }
            var request = pool.submit(() -> {
                try (var a = f.admin()) {
                    return result(() -> f.service.command(c));
                }
            });
            f.awaitDatabaseLock(f.app + "." + table);
            holder.commit();
            assertThat(request.get(5, TimeUnit.SECONDS)).isEqualTo("ZS_SOURCE_RETIRED");
            assertThat(f.root.queryForObject(
                    "SELECT count(*) FROM " + f.app + ".source_assignment WHERE source_stream_id=?", Long.class,
                    stream)).isZero();
            try (var a = f.admin()) {
                assertThatThrownBy(() -> f.service.operation(c.operationId())).isInstanceOf(ZoneSourceFailure.class)
                        .extracting("code").isEqualTo("ZS_OPERATION_NOT_FOUND");
            }
        } finally {
            pool.shutdownNow();
        }
    }
    @ParameterizedTest
    @ValueSource(strings = {"delete", "type", "sensor-zone", "zone-farm"})
    void targetChangeWhileRequestWaitsCannotCreateHalfState(String change) throws Exception {
        var t = f.target();
        var other = f.target();
        long empty = new TransactionTemplate(f.manager).execute(tx -> {
            var z = Zone.builder().code("TEST-empty-" + UUID.randomUUID()).farm(f.em.find(Farm.class, other.farm()))
                    .build();
            f.em.persist(z);
            f.em.flush();
            return z.getId();
        });
        var c = f.command(f.assign(t, t.stream()));
        var pool = Executors.newSingleThreadExecutor();
        try (var holder = TestDatabaseGuard.connection()) {
            holder.setAutoCommit(false);
            try (var st = holder.createStatement()) {
                String sql = switch (change) {
                    case "delete" -> "DELETE FROM " + f.app + ".sensor WHERE id=" + t.sensor();
                    case "type" -> "UPDATE " + f.app + ".sensor SET type='HUMIDITY' WHERE id=" + t.sensor();
                    case "sensor-zone" ->
                        "UPDATE " + f.app + ".sensor SET zone_id=" + empty + " WHERE id=" + t.sensor();
                    default -> "UPDATE " + f.app + ".zone SET farm_id=" + other.farm() + " WHERE id=" + t.zone();
                };
                st.execute(sql);
            }
            var request = pool.submit(() -> {
                try (var a = f.admin()) {
                    return result(() -> f.service.command(c));
                }
            });
            f.awaitDatabaseLock(f.app + (change.equals("zone-farm") ? ".zone" : ".sensor"));
            holder.commit();
            assertThat(request.get(5, TimeUnit.SECONDS)).isIn("ZS_ASSIGNMENT_CONFLICT", "ZS_TARGET_MISMATCH");
            assertThat(f.root.queryForObject(
                    "SELECT count(*) FROM " + f.app + ".source_assignment WHERE source_stream_id=?", Long.class,
                    t.stream())).isZero();
            try (var a = f.admin()) {
                assertThatThrownBy(() -> f.service.operation(c.operationId())).isInstanceOf(ZoneSourceFailure.class)
                        .extracting("code").isEqualTo("ZS_OPERATION_NOT_FOUND");
            }
        } finally {
            pool.shutdownNow();
        }
    }
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void sameActorUuidDifferentBodyTwoServiceInstancesWaitThenConflict(boolean reverse) throws Exception {
        var t = f.target();
        var original = s.node(t);
        var altered = new LinkedHashMap<>(original);
        altered.put("reason", "TEST-other-body");
        var a = f.command(reverse ? altered : original);
        var b = f.command(reverse ? original : altered);
        var replica = s.service(true, f.catalog);
        var pool = Executors.newFixedThreadPool(2);
        var held = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        long nodes = f.root.queryForObject("SELECT count(*) FROM " + f.app + ".source_node", Long.class);
        try {
            var first = pool.submit(() -> {
                try (var actor = f.admin()) {
                    return new TransactionTemplate(f.manager).execute(tx -> {
                        var r = f.service.command(a);
                        held.countDown();
                        try {
                            release.await(3, TimeUnit.SECONDS);
                        } catch (InterruptedException e) {
                            throw new IllegalStateException(e);
                        }
                        return r;
                    });
                }
            });
            assertThat(held.await(5, TimeUnit.SECONDS)).isTrue();
            var second = pool.submit(() -> {
                try (var actor = f.admin()) {
                    return result(() -> replica.command(b));
                }
            });
            f.awaitDatabaseLock("pg_advisory_xact_lock");
            release.countDown();
            first.get(5, TimeUnit.SECONDS);
            assertThat(second.get(5, TimeUnit.SECONDS)).isEqualTo("ZS_OPERATION_BODY_CONFLICT");
            assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app + ".source_node", Long.class))
                    .isEqualTo(nodes + 1);
            try (var actor = f.admin()) {
                assertThat(f.service.operation(a.operationId())).containsEntry("reason",
                        ZoneSourceServiceTestAccess.text(a, "reason"));
            }
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }
}
