package ctu.project.duricare.telemetry.source;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.source.entity.SourceProvider;
import ctu.project.duricare.telemetry.source.exception.ZoneSourceFailure;
import ctu.project.duricare.telemetry.source.service.ZoneSourceCodec;
import ctu.project.duricare.telemetry.source.service.ZoneSourceCodecTestAccess;
import ctu.project.duricare.telemetry.source.service.ZoneSourceService;
import ctu.project.duricare.telemetry.source.service.ZoneSourceServiceTestAccess;
import ctu.project.duricare.testing.IsolatedDatabaseTest;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Real disposable PostgreSQL and production services; simulated per-statement RTT only. */
@IsolatedDatabaseTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ZoneSourceLatencyTest {
    ZoneSourceProtocolSupport support;
    @BeforeAll
    void start() throws Exception {
        support = new ZoneSourceProtocolSupport();
        support.start();
    }
    @AfterAll
    void stop() {
        if (support != null) {
            support.close();
        }
    }

    @ParameterizedTest
    @ValueSource(longs = {0, 125, 145})
    void initialPausedNitrogenBindingRetainsAtomicityAndFitsDeadline(long delay) throws Exception {
        var s = support;
        var f = s.f;
        var original = f.target();
        long nitrogen = new TransactionTemplate(f.manager).execute(tx -> {
            var sensor = new Sensor();
            sensor.setZone(f.em.find(Zone.class, original.zone()));
            sensor.setType(SensorType.SOIL_N);
            sensor.setUnit("mg/kg");
            f.em.persist(sensor);
            f.em.flush();
            return sensor.getId();
        });
        var t = new ZoneSourceIntegrationTest.Target(original.farm(), original.zone(), nitrogen, original.code(),
                original.provider(), original.stream());
        var i = s.unboundIot(t, SensorType.SOIL_N, "mg/kg", 11L);
        long mappingVersion = f.root.queryForObject(
                "SELECT version FROM " + f.app + ".iotlab_stream_mapping WHERE id=?", Long.class, i.mapping());
        var body = f.assign(t, i.stream());
        body.putAll(ZoneSourceServiceTestAccess.map("mqttTopic", null, "expectedUnit", "mg/kg",
                "expectedExternalSensorId", "11", "mappingId", "" + i.mapping(), "expectedMappingVersion",
                "" + mappingVersion, "bindIfUnbound", true));
        var command = f.command(body);
        String before = s.state();
        String failure = null;
        Map<String, Object> receipt = null;
        s.trace.begin();
        s.trace.statementDelayMillis = delay;
        long began = System.nanoTime();
        try (var admin = f.admin()) {
            receipt = f.service.command(command).receipt();
        } catch (ZoneSourceFailure error) {
            failure = error.code();
        } finally {
            s.trace.active = false;
            s.trace.statementDelayMillis = 0;
        }
        long elapsed = (System.nanoTime() - began) / 1_000_000;
        var metric = new LinkedHashMap<String, Object>();
        metric.put("injectedStatementDelayMillis", delay);
        metric.put("elapsedMillis", elapsed);
        metric.put("statementEvents", s.trace.events.size());
        metric.put("failure", failure);
        metric.put("success", receipt != null);
        Path out = Path.of("target/zone-source-latency");
        Files.createDirectories(out);
        Files.writeString(out.resolve(delay + "-" + command.operationId() + ".json"),
                ZoneSourceCodecTestAccess.JSON.writerWithDefaultPrettyPrinter().writeValueAsString(metric));
        s.save("latency-" + delay);
        if (failure != null) {
            assertThat(s.state()).as("failed command must leave no effects").isEqualTo(before);
        }
        assertThat(failure).as("initial binding under " + delay + "ms simulated statement RTT; elapsed=" + elapsed)
                .isNull();
        assertThat(elapsed).as("bounded local latency regression, not a remote SLA").isLessThan(11000);
        try (var admin = f.admin()) {
            assertThat(f.service.command(command).replayed()).isTrue();
        }
        assertThat(receipt.get("effects"))
                .isEqualTo(ZoneSourceServiceTestAccess.map("assignmentClosed", false, "assignmentOpened", true,
                        "pollingStateChanged", false, "legacyMqttMayContinue", false, "deviceOrBrokerStopped", false));
        assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.privateSchema + ".operation WHERE operation_id=?",
                Long.class, command.operationId())).isEqualTo(1);
        assertThat(f.root.queryForObject("SELECT source_stream_id FROM " + f.app + ".iotlab_stream_mapping WHERE id=?",
                Long.class, i.mapping())).isEqualTo(i.stream());
        assertThat(f.root.queryForObject("SELECT enabled FROM " + f.app + ".iotlab_stream_mapping WHERE id=?",
                Boolean.class, i.mapping())).isFalse();
        assertThat(f.root.queryForObject(
                "SELECT consecutive_failures FROM " + f.app + ".iotlab_mapping_progress WHERE mapping_id=?",
                Integer.class, i.mapping())).isEqualTo(3);
        assertThat(f.root.queryForObject(
                "SELECT pending_from IS NOT NULL FROM " + f.app + ".iotlab_stream_mapping WHERE id=?", Boolean.class,
                i.mapping())).isTrue();
    }

    @Test
    void bindingWitnessCannotBeReusedForAnotherMappingOrTransaction() {
        var f = support.f;
        var t = f.target();
        var i = support.unboundIot(t);
        String before = support.state();
        try (var admin = f.admin()) {
            var locked = f.db.transaction(false, () -> {
                var proof = f.coordinator.lock(List.of(i.stream()), t.sensor(), i.mapping());
                assertThatThrownBy(() -> f.coordinator.requireBindingLocks(proof, i.stream(), i.mapping() + 100000))
                        .hasMessageContaining("ZS_ASSIGNMENT_CONFLICT");
                return proof;
            });
            assertThatThrownBy(() -> f.db.transaction(false, () -> {
                f.binding.bindPrepared(i.mapping(), i.stream(), 0, locked);
                return null;
            })).hasMessageContaining("ZS_ASSIGNMENT_CONFLICT");
            assertThatThrownBy(() -> f.binding.bindPrepared(i.mapping(), i.stream(), 0, locked))
                    .isInstanceOf(IllegalTransactionStateException.class);
        }
        assertThat(support.state()).isEqualTo(before);
    }

    @Test
    void batchedLimitsRemainTransactionLocalAndExact() {
        var f = support.f;
        var outside = f.db.jdbc().queryForMap(
                "SELECT current_setting('lock_timeout') AS lock_timeout,current_setting('statement_timeout') AS statement_timeout,current_setting('idle_in_transaction_session_timeout') AS idle_timeout");
        f.db.transaction(false, () -> {
            f.db.routingLimits();
            assertThat(f.db.jdbc().queryForMap(
                    "SELECT current_setting('lock_timeout') AS lock_timeout,current_setting('statement_timeout') AS statement_timeout,current_setting('idle_in_transaction_session_timeout') AS idle_timeout"))
                    .containsEntry("lock_timeout", "2s").containsEntry("statement_timeout", "5s")
                    .containsEntry("idle_timeout", "10s");
            return null;
        });
        assertThat(f.db.jdbc().queryForMap(
                "SELECT current_setting('lock_timeout') AS lock_timeout,current_setting('statement_timeout') AS statement_timeout,current_setting('idle_in_transaction_session_timeout') AS idle_timeout"))
                .isEqualTo(outside);
    }
    @Test
    void referenceRefreshReplacesStaleManagedStateAndLoadsUninitializedReferences() {
        var f = support.f;
        var t = f.target();
        try (var admin = f.admin()) {
            f.db.transaction(false, () -> {
                var cached = f.em.find(SourceProvider.class, t.provider());
                assertThat(cached.getRetiredAt()).isNull();
                f.root.update("UPDATE " + f.app + ".source_provider SET display_name='TEST-fresh-read' WHERE id=?",
                        t.provider());
                f.coordinator.lock(List.of(t.stream()), t.sensor(), null);
                assertThat(f.coordinator.refreshed(SourceProvider.class, t.provider()).getDisplayName())
                        .isEqualTo("TEST-fresh-read");
                f.em.clear();
                assertThat(f.coordinator.refreshed(SourceProvider.class, t.provider()).getDisplayName())
                        .isEqualTo("TEST-fresh-read");
                return null;
            });
        }
    }

}
