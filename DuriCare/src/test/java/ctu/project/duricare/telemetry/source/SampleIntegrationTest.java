package ctu.project.duricare.telemetry.source;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;
import ctu.project.duricare.telemetry.iotlab.dto.IotLabRunTrigger;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabRunLogRepository;
import ctu.project.duricare.telemetry.iotlab.sample.config.SampleSettings;
import ctu.project.duricare.telemetry.iotlab.sample.controller.SampleAdvice;
import ctu.project.duricare.telemetry.iotlab.sample.controller.SampleController;
import ctu.project.duricare.telemetry.iotlab.sample.exception.SampleFailure;
import ctu.project.duricare.telemetry.iotlab.sample.repository.SampleCatalog;
import ctu.project.duricare.telemetry.iotlab.sample.repository.SampleStore;
import ctu.project.duricare.telemetry.iotlab.sample.repository.SampleTestSupport;
import ctu.project.duricare.telemetry.iotlab.sample.service.ISampleService;
import ctu.project.duricare.telemetry.iotlab.sample.service.SampleCodec;
import ctu.project.duricare.telemetry.iotlab.sample.service.SampleService;
import ctu.project.duricare.telemetry.iotlab.service.IotLabExecutionGate;
import ctu.project.duricare.telemetry.iotlab.service.IotLabRunLogService;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.exception.SourceIdentityException;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;
import ctu.project.duricare.telemetry.source.service.IdempotentReadingWriter;
import ctu.project.duricare.telemetry.source.service.ZoneSourceCodec;
import ctu.project.duricare.telemetry.source.service.ZoneSourceCodecTestAccess;
import ctu.project.duricare.telemetry.source.service.ZoneSourceService;
import ctu.project.duricare.telemetry.source.service.ZoneSourceServiceTestAccess;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.from;

@IsolatedDatabaseTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SampleIntegrationTest {
    ZoneSourceProtocolSupport s;
    ZoneSourceProtocolSupport.Fixture f;
    SampleStore store;
    SampleCatalog catalog;
    SampleService service;
    IotLabProperties properties;
    IotLabExecutionGate gate;
    HttpServer provider;
    final AtomicInteger authCalls = new AtomicInteger(), dataCalls = new AtomicInteger();
    volatile String providerBody = "{\"count\":0,\"value\":[]}";
    volatile int providerStatus = 200;
    volatile boolean unauthorizedOnce;
    volatile Runnable beforeReply = () -> {
    };
    final List<String> requests = Collections.synchronizedList(new ArrayList<>());
    ZoneSourceIntegrationTest.Target target;
    ZoneSourceProtocolSupport.Iot route;
    SampleCodec.Command command;
    @BeforeAll
    void start() throws Exception {
        s = new ZoneSourceProtocolSupport();
        s.start();
        f = s.f;
        f.root.execute(f.resource("iotlab-sample-expand.sql").replace("__APP_SCHEMA__", f.app)
                .replace("__RUNTIME_ROLE__", f.role).replace("duricare_source_ops", f.privateSchema));
        properties = new IotLabProperties();
        properties.setEnabled(false);
        properties.setUsername("TEST");
        properties.setPassword("TEST-only");
        provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        provider.setExecutor(Executors.newCachedThreadPool());
        provider.createContext("/auth", e -> {
            authCalls.incrementAndGet();
            e.getRequestBody().readAllBytes();
            byte[] b = "{\"access_token\":\"TEST-local-only\",\"expires_in\":3600}".getBytes(StandardCharsets.UTF_8);
            e.sendResponseHeaders(200, b.length);
            e.getResponseBody().write(b);
            e.close();
        });
        provider.createContext("/observations", e -> {
            dataCalls.incrementAndGet();
            String request = new String(e.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(e.getRequestURI() + " " + request);
            beforeReply.run();
            byte[] b = providerBody.getBytes(StandardCharsets.UTF_8);
            e.sendResponseHeaders(unauthorizedOnce && dataCalls.get() == 1 ? 401 : providerStatus, b.length);
            e.getResponseBody().write(b);
            e.close();
        });
        provider.start();
        String base = "http://127.0.0.1:" + provider.getAddress().getPort();
        properties.setAuthUrl(base + "/auth");
        properties.setApiUrl(base);
        var schema = new SourceSchemaCheck(f.db.jdbc(), f.factory.getObject());
        catalog = new SampleCatalog(schema);
        gate = new IotLabExecutionGate();
        store = new SampleStore(f.ds, f.manager, schema, f.users, new SampleSettings(true, true),
                new SourceIdentityProperties(true, false), properties, f.coordinator, f.catalog, catalog);
        var writer = f
                .proxy(new IdempotentReadingWriter(f.db.jdbc(), schema, new SourceIdentityProperties(true, false)));
        service = new SampleService(store, SampleTestSupport.transport(properties), writer, gate);
        if (Boolean.getBoolean("its.captureCatalog")) {
            try (var actor = f.admin()) {
                Files.createDirectories(Path.of("target/its-evidence"));
                Files.writeString(Path.of("target/its-evidence/catalog.json"),
                        SampleTestSupport.snapshot(store, catalog));
            }
        }
    }
    @AfterAll
    void stop() {
        if (provider != null) {
            provider.stop(0);
        }
        if (s != null) {
            s.close();
        }
    }
    @BeforeEach
    void reset() {
        Assumptions.assumeFalse(Boolean.getBoolean("its.captureCatalog"));
        authCalls.set(0);
        dataCalls.set(0);
        providerBody = "{\"count\":0,\"value\":[]}";
        providerStatus = 200;
        unauthorizedOnce = false;
        beforeReply = () -> {
        };
        requests.clear();
        target = f.target();
        route = s.unboundIot(target, SensorType.TEMPERATURE, "C", 11L);
        var body = f.assign(target, route.stream());
        body.putAll(ZoneSourceServiceTestAccess.map("mqttTopic", null, "mappingId", "" + route.mapping(),
                "expectedMappingVersion", "0", "expectedExternalSensorId", "11", "bindIfUnbound", true,
                "reactivatePolling", false));
        try (var actor = f.admin()) {
            f.service.command(f.command(body));
        }
        route = new ZoneSourceProtocolSupport.Iot(route.stream(), route.mapping(), f.assignment(route.stream()));
        f.root.update(
                "UPDATE " + f.app
                        + ".iotlab_stream_mapping SET pending_from=NULL,pending_to=NULL,pending_end=NULL WHERE id=?",
                route.mapping());
        f.root.update(
                "UPDATE " + f.app
                        + ".iotlab_mapping_progress SET blocked_since=NULL,restart_from=NULL WHERE mapping_id=?",
                route.mapping());
        command = command(UUID.randomUUID());
    }
    SampleCodec.Command command(UUID op) {
        long v = f.root.queryForObject("SELECT version FROM " + f.app + ".iotlab_stream_mapping WHERE id=?", Long.class,
                route.mapping());
        var now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        var fmt = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);
        return SampleCodec.parse(ZoneSourceCodecTestAccess.JSON.writeValueAsBytes(ZoneSourceServiceTestAccess.map(
                "contractVersion", "ITS-1", "kind", "CAPTURE_SAMPLE", "operationId", op.toString(), "mappingId",
                "" + route.mapping(), "expectedMappingVersion", "" + v, "sourceStreamId", "" + route.stream(),
                "assignmentId", "" + route.assignment(), "expectedAssignmentVersion", "1", "sensorId",
                "" + target.sensor(), "zoneCode", target.code(), "from", fmt.format(now.minusSeconds(3600)), "to",
                fmt.format(now.minusSeconds(120)), "reason", "TEST bounded sample")));
    }
    String observed() {
        return command.from().plusSeconds(30).toString();
    }
    String rawStream() {
        return f.root.queryForObject("SELECT stream_id::text FROM " + f.app + ".iotlab_stream_mapping WHERE id=?",
                String.class, route.mapping());
    }
    String observation(String id, String value) {
        return ZoneSourceCodecTestAccess.JSON.writeValueAsString(
                Map.of("dataStreamId", rawStream(), "id", id, "result", value, "resultTime", observed()));
    }
    void page(String id, String value) {
        providerBody = "{\"count\":1,\"value\":[" + observation(id, value) + "]}";
    }
    ISampleService.Response execute() {
        try (var a = f.admin()) {
            return service.execute(command);
        }
    }
    Map<String, Object> read() {
        try (var a = f.admin()) {
            return service.read(command.operationId());
        }
    }
    @Test
    void emptyReplayHasNoProviderIOAndHistoricalResult() {
        String before = s.state();
        var result = execute();
        assertThat(result.status()).isEqualTo(201);
        assertThat(result.body()).containsEntry("outcome", "EMPTY").containsEntry("httpReservations", 2)
                .containsEntry("resultSemantics", "HISTORICAL_SAMPLE");
        assertThat(s.state()).isEqualTo(before);
        assertThat(authCalls).hasValue(1);
        assertThat(dataCalls).hasValue(1);
        try (var a = f.admin()) {
            assertThat(service.execute(command).status()).isEqualTo(200);
        }
        assertThat(dataCalls).hasValue(1);
        assertThat(read()).containsEntry("replayed", true);
        assertThat(requests.get(0)).contains("top=10&skip=0&count=true").endsWith("[" + rawStream() + "]");
    }
    @Test
    void insertsExactProvenanceAndDuplicateIsNoNewRows() {
        String id = "TEST-" + UUID.randomUUID();
        page(id, "27 C");
        var r = execute();
        assertThat(r.body()).containsEntry("outcome", "COMPLETED_SAMPLE");
        var row = f.root.queryForMap("SELECT * FROM " + f.app + ".sensor_reading WHERE external_id=?", id);
        assertThat(row).containsEntry("source_stream_id", route.stream())
                .containsEntry("source_assignment_id", route.assignment()).containsEntry("sensor_id", target.sensor())
                .containsEntry("observed_unit", "C");
        assertThat(row.get("record_at").toString()).isNotNull();
        command = command(UUID.randomUUID());
        assertThat(execute().body()).containsEntry("outcome", "NO_NEW_ROWS");
    }
    @Test
    void legacyCollisionNeverBackfills() {
        String id = "TEST-legacy-" + UUID.randomUUID();
        f.root.update(
                "INSERT INTO " + f.app
                        + ".sensor_reading(sensor_id,value,record_at,source,external_id) VALUES(?,27,?,'IOTLAB',?)",
                target.sensor(), Timestamp.from(Instant.parse(observed())), id);
        page(id, "27 C");
        assertThat(execute().body()).containsEntry("outcome", "LEGACY_COLLISION");
        assertThat(f.root.queryForObject(
                "SELECT source_stream_id IS NULL FROM " + f.app + ".sensor_reading WHERE external_id=?", Boolean.class,
                id)).isTrue();
        assertThat(((Map<?, ?>) ((List<?>) read().get("items")).get(0)).get("readingId")).isNull();
    }
    @Test
    void changedBodyAndDifferentAdminCannotReplay() {
        execute();
        var changed = new TreeMap<>(command.body());
        changed.put("reason", "TEST changed");
        var other = new SampleCodec.Command(command.operationId(), Collections.unmodifiableSortedMap(changed));
        try (var a = f.admin()) {
            assertThatThrownBy(() -> service.execute(other)).extracting("code")
                    .isEqualTo("ITS_OPERATION_BODY_CONFLICT");
        }
        var admin = s.account(Role.ADMIN, null);
        try (var a = s.identity(admin)) {
            assertThatThrownBy(() -> service.read(command.operationId())).extracting("status").isEqualTo(404);
        }
        assertThat(dataCalls).hasValue(1);
    }
    @ParameterizedTest
    @ValueSource(strings = {"enabled", "version", "pending", "blocked", "retired", "closed"})
    void admissionRejectsStaleOrUnsafeRouteWithoutHTTP(String kind) {
        switch (kind) {
            case "enabled" -> f.root.update("UPDATE " + f.app + ".iotlab_stream_mapping SET enabled=true WHERE id=?",
                    route.mapping());
            case "version" -> f.root.update(
                    "UPDATE " + f.app + ".iotlab_stream_mapping SET version=version+1 WHERE id=?", route.mapping());
            case "pending" -> f.root.update(
                    "UPDATE " + f.app + ".iotlab_stream_mapping SET pending_from=clock_timestamp() WHERE id=?",
                    route.mapping());
            case "blocked" -> f.root.update(
                    "UPDATE " + f.app
                            + ".iotlab_mapping_progress SET blocked_since=clock_timestamp() WHERE mapping_id=?",
                    route.mapping());
            case "retired" -> f.root.update(
                    "UPDATE " + f.app + ".source_stream SET retired_at=clock_timestamp() WHERE id=?", route.stream());
            case "closed" ->
                f.root.update("UPDATE " + f.app + ".source_assignment SET effective_to=clock_timestamp() WHERE id=?",
                        route.assignment());
        }
        try (var a = f.admin()) {
            assertThatThrownBy(() -> service.execute(command)).isInstanceOf(RuntimeException.class);
        }
        assertThat(authCalls).hasValue(0);
        assertThat(dataCalls).hasValue(0);
    }
    @Test
    void providerFailureDoesNotRetryOrMutateMapping() {
        providerStatus = 503;
        String before = s.state();
        assertThat(execute().body()).containsEntry("outcome", "FAILED").containsEntry("safeErrorCode",
                "ITS_PROVIDER_REJECTED");
        assertThat(dataCalls).hasValue(1);
        assertThat(s.state()).isEqualTo(before);
    }
    @Test
    void accountChangeAfterFetchFencesAllWrites() {
        page("TEST-" + UUID.randomUUID(), "27 C");
        beforeReply = () -> f.root.update("UPDATE " + f.app + ".app_user SET enabled=false WHERE id=?", f.adminId);
        try {
            assertThatThrownBy(this::execute).isInstanceOf(ForbiddenException.class);
            assertThat(f.root.queryForObject("SELECT count(*) FROM duricare_iotlab_sample.item WHERE operation_id=?",
                    Long.class, command.operationId())).isZero();
        } finally {
            f.root.update("UPDATE " + f.app + ".app_user SET enabled=true WHERE id=?", f.adminId);
        }
    }
    @Test
    void normalWriterStillRejectsPausedAndNoPublicPermitConstructor() {
        var schema = new SourceSchemaCheck(f.db.jdbc(), f.factory.getObject());
        var w = f.proxy(new IdempotentReadingWriter(f.db.jdbc(), schema, new SourceIdentityProperties(true, false)));
        var at = Instant.parse(observed());
        var value = new IdempotentReadingWriter.Acquisition(route.stream(), route.assignment(), target.sensor(),
                "IOTLAB", "TEST-" + UUID.randomUUID(), 27, at, at, at, UUID.randomUUID(), "PROVIDER_RESULT_TIME",
                "PROVIDER_AUTH", "C", route.mapping(), command.id("expectedMappingVersion"));
        assertThatThrownBy(() -> w.write(value)).isInstanceOf(SourceIdentityException.class);
        assertThatThrownBy(() -> w.writeSample(value, null)).isInstanceOf(RuntimeException.class);
        assertThat(SampleService.Permit.class.getConstructors()).isEmpty();
    }

    @Test
    void reauthenticationHasExactlyFourCommittedReservations() {
        unauthorizedOnce = true;
        assertThat(execute().body()).containsEntry("outcome", "EMPTY").containsEntry("httpReservations", 4);
        assertThat(authCalls).hasValue(2);
        assertThat(dataCalls).hasValue(2);
    }
    @Test
    void oversizedProviderBodyFailsWithoutRows() {
        providerBody = " ".repeat(5_000_001);
        assertThat(execute().body()).containsEntry("outcome", "FAILED").containsEntry("safeErrorCode",
                "ITS_PROVIDER_RESPONSE_INVALID");
        assertThat(dataCalls).hasValue(1);
        assertThat(((List<?>) read().get("items"))).isEmpty();
    }
    @Test
    void physicalHttpSeesNoOpenBusinessTransaction() {
        var checks = new AtomicInteger();
        beforeReply = () -> {
            assertThat(f.root.queryForObject(
                    "SELECT count(*) FROM pg_stat_activity WHERE datname=current_database() AND state='idle in transaction'",
                    Long.class)).isZero();
            long reserved = f.root.queryForObject(
                    "SELECT reserved_http FROM duricare_iotlab_sample.operation WHERE operation_id=?", Long.class,
                    command.operationId());
            assertThat(reserved).isEqualTo(2);
            checks.incrementAndGet();
        };
        execute();
        assertThat(checks).hasValue(1);
    }
    @Test
    void ledgerRollbackAlsoRollsBackReading() {
        String id = "TEST-atomic-" + UUID.randomUUID();
        page(id, "27 C");
        beforeReply = () -> s.trace.failAfter = q -> q.startsWith("insert into duricare_iotlab_sample.item");
        try {
            assertThatThrownBy(this::execute).isInstanceOf(SampleFailure.class).extracting("code")
                    .isEqualTo("ITS_STORE_UNAVAILABLE");
        } finally {
            s.trace.reset();
        }
        assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app + ".sensor_reading WHERE external_id=?",
                Long.class, id)).isZero();
        assertThat(((List<?>) read().get("items"))).isEmpty();
    }
    @Test
    void lostReadingCommitAcknowledgementRetainsAtomicReceiptAndNeverReexecutes() {
        String id = "TEST-lost-" + UUID.randomUUID();
        page(id, "27 C");
        beforeReply = () -> s.trace.failAfter = q -> {
            if (q.startsWith("insert into duricare_iotlab_sample.item")) {
                s.trace.lostCommit.set(true);
            }
            return false;
        };
        try {
            assertThatThrownBy(this::execute).isInstanceOf(SampleFailure.class).extracting("code")
                    .isEqualTo("ITS_STORE_UNAVAILABLE");
        } finally {
            s.trace.reset();
        }
        assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app + ".sensor_reading WHERE external_id=?",
                Long.class, id)).isEqualTo(1);
        assertThat((List<?>) read().get("items")).hasSize(1);
        assertThat(execute().status()).isEqualTo(202);
        assertThat(dataCalls).hasValue(1);
    }
    @Test
    void lostAdmissionAcknowledgementNeverSendsHttp() {
        s.trace.lostCommit.set(true);
        try {
            assertThatThrownBy(this::execute).isInstanceOf(SampleFailure.class);
        } finally {
            s.trace.reset();
        }
        assertThat(read()).containsEntry("state", "ADMITTED");
        assertThat(execute().status()).isEqualTo(202);
        assertThat(authCalls).hasValue(0);
        assertThat(dataCalls).hasValue(0);
    }
    @Test
    void concurrentReplayAndSecondOperationObserveDurableSlot() throws Exception {
        var arrived = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        beforeReply = () -> {
            arrived.countDown();
            try {
                if (!release.await(6, TimeUnit.SECONDS)) {
                    throw new AssertionError("TEST provider latch");
                }
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
        };
        var executor = Executors.newSingleThreadExecutor();
        var first = executor.submit(this::execute);
        try {
            assertThat(arrived.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(execute().status()).isEqualTo(202);
            var other = command(UUID.randomUUID());
            try (var actor = f.admin()) {
                assertThatThrownBy(() -> service.execute(other)).extracting("code").isEqualTo("ITS_MAPPING_BUSY");
            }
        } finally {
            release.countDown();
        }
        assertThat(first.get(8, TimeUnit.SECONDS).body()).containsEntry("outcome", "EMPTY");
        executor.shutdownNow();
        assertThat(dataCalls).hasValue(1);
    }
    @Test
    void noResumeAndHttpReservationBudgetCannotWiden() {
        Object admitted;
        try (var actor = f.admin()) {
            admitted = SampleTestSupport.admit(store, command);
            SampleTestSupport.start(store, admitted);
            for (int i = 0; i < 4; i++) {
                SampleTestSupport.reserve(store, admitted);
            }
            assertThatThrownBy(() -> SampleTestSupport.reserve(store, admitted)).extracting("code")
                    .isEqualTo("ITS_HTTP_LIMIT");
        }
        assertThat(execute().status()).isEqualTo(202);
        assertThat(authCalls).hasValue(0);
        assertThat(read()).containsEntry("httpReservations", 4);
    }
    @Test
    void sourceMoveAfterFetchStopsMutationWithoutCheckpointChange() {
        page("TEST-stale-" + UUID.randomUUID(), "27 C");
        String mapping = f.root.queryForObject(
                "SELECT to_jsonb(m)::text FROM " + f.app + ".iotlab_stream_mapping m WHERE id=?", String.class,
                route.mapping());
        beforeReply = () -> f.root.update(
                "UPDATE " + f.app + ".source_stream SET retired_at=clock_timestamp() WHERE id=?", route.stream());
        assertThat(execute().body()).containsEntry("outcome", "ABORTED");
        assertThat((List<?>) read().get("items")).isEmpty();
        assertThat(
                f.root.queryForObject("SELECT to_jsonb(m)::text FROM " + f.app + ".iotlab_stream_mapping m WHERE id=?",
                        String.class, route.mapping()))
                .isEqualTo(mapping);
    }
    @Test
    void mixedUnitsArePartialAndLargeCountIsTruncated() {
        String first = observation("TEST-good-" + UUID.randomUUID(), "27 C"),
                second = observation("TEST-unit-" + UUID.randomUUID(), "27 mg/kg");
        providerBody = "{\"count\":12,\"value\":[" + first + "," + second + "]}";
        var b = execute().body();
        assertThat(b).containsEntry("outcome", "PARTIAL").containsEntry("truncated", true)
                .containsEntry("providerCount", 12L);
        assertThat((Map<String, Object>) b.get("statistics")).containsEntry("inserted", 1).containsEntry("skipped", 1);
    }
    @Test
    void countAboveTenIsNeverFullWindowSuccess() {
        page("TEST-limit-" + UUID.randomUUID(), "27 C");
        providerBody = providerBody.replace("\"count\":1", "\"count\":11");
        assertThat(execute().body()).containsEntry("outcome", "LIMIT_REACHED").containsEntry("truncated", true);
    }
    @Test
    void immutableHistoryAndCatalogDriftFailClosed() {
        execute();
        for (String sql : List.of("DELETE FROM duricare_iotlab_sample.operation",
                "UPDATE duricare_iotlab_sample.operation SET reserved_http=0",
                "TRUNCATE duricare_iotlab_sample.item")) {
            assertThatThrownBy(() -> f.db.jdbc().execute(sql)).isInstanceOf(DataAccessException.class);
        }
        f.root.execute("CREATE INDEX test_its_drift ON duricare_iotlab_sample.operation(state)");
        try {
            assertThatThrownBy(this::read).extracting("code").isEqualTo("ITS_SCHEMA_NOT_READY");
        } finally {
            f.root.execute("DROP INDEX duricare_iotlab_sample.test_its_drift");
        }
        assertThat(read()).containsEntry("outcome", "EMPTY");
    }
    @Test
    void getDerivesExpiryWithoutWriteAndNewOperationReplacesOnlyExpiredSlot() throws Exception {
        Object admitted;
        try (var actor = f.admin()) {
            admitted = SampleTestSupport.admit(store, command);
            SampleTestSupport.start(store, admitted);
        }
        // Owner-only fixture aging. Production guard is restored before exercising the application;
        // no production Clock/SQL bypass exists, and the exact catalog is checked again by GET.
        f.root.execute("ALTER TABLE duricare_iotlab_sample.operation DISABLE TRIGGER its_operation_guard");
        try {
            f.root.update(
                    "UPDATE duricare_iotlab_sample.operation SET created_at=n.t-interval '91 seconds',deadline_at=n.t-interval '1 second' FROM (SELECT clock_timestamp() AS t) n WHERE operation_id=?",
                    command.operationId());
        } finally {
            f.root.execute("ALTER TABLE duricare_iotlab_sample.operation ENABLE TRIGGER its_operation_guard");
        }
        String before = f.root.queryForObject(
                "SELECT to_jsonb(o)::text FROM duricare_iotlab_sample.operation o WHERE operation_id=?", String.class,
                command.operationId());
        assertThat(read()).containsEntry("state", "EXPIRED");
        assertThat(f.root.queryForObject(
                "SELECT to_jsonb(o)::text FROM duricare_iotlab_sample.operation o WHERE operation_id=?", String.class,
                command.operationId())).isEqualTo(before);
        try (var actor = f.admin()) {
            assertThatThrownBy(() -> SampleTestSupport.reserve(store, admitted)).extracting("code")
                    .isEqualTo("ITS_EXPIRED");
        }
        command = command(UUID.randomUUID());
        assertThat(execute().body()).containsEntry("outcome", "EMPTY");
    }

    SampleService configured(SampleSettings flags, SourceIdentityProperties ids, IotLabProperties props) {
        var schema = new SourceSchemaCheck(f.db.jdbc(), f.factory.getObject());
        var st = new SampleStore(f.ds, f.manager, schema, f.users, flags, ids, props, f.coordinator, f.catalog,
                catalog);
        return new SampleService(st, SampleTestSupport.transport(props),
                f.proxy(new IdempotentReadingWriter(f.db.jdbc(), schema, new SourceIdentityProperties(true, false))),
                gate);
    }
    @ParameterizedTest
    @ValueSource(strings = {"off", "global-on", "metadata-off", "scoped-on", "farm-off"})
    void unsafeFlagsHaveNoPrivateWritesOrNetwork(String variant) {
        long before = f.root.queryForObject("SELECT count(*) FROM duricare_iotlab_sample.operation", Long.class);
        var props = new IotLabProperties();
        props.setEnabled(variant.equals("global-on"));
        var svc = configured(new SampleSettings(!variant.equals("off"), !variant.equals("farm-off")),
                new SourceIdentityProperties(!variant.equals("metadata-off"), variant.equals("scoped-on")), props);
        try (var a = f.admin()) {
            assertThatThrownBy(() -> svc.execute(command)).isInstanceOf(SampleFailure.class).extracting("code")
                    .isEqualTo(variant.equals("off") ? "ITS_DISABLED" : "ITS_RUNTIME_NOT_READY");
        }
        assertThat(f.root.queryForObject("SELECT count(*) FROM duricare_iotlab_sample.operation", Long.class))
                .isEqualTo(before);
        assertThat(authCalls).hasValue(0);
    }
    @Test
    void roleAndEnabledAccountCheckedBeforeFeatureAndTargets() {
        for (var role : List.of(Role.OWNER, Role.EXPERT)) {
            var account = s.account(role, role == Role.OWNER ? target.farm() : null);
            try (var a = s.identity(account)) {
                assertThatThrownBy(service::authorize).isInstanceOf(ForbiddenException.class);
                assertThatThrownBy(() -> service.execute(command)).isInstanceOf(ForbiddenException.class);
            }
        }
        f.root.update("UPDATE " + f.app + ".app_user SET enabled=false WHERE id=?", f.adminId);
        try (var a = f.admin()) {
            assertThatThrownBy(service::authorize).isInstanceOf(ForbiddenException.class);
        } finally {
            f.root.update("UPDATE " + f.app + ".app_user SET enabled=true WHERE id=?", f.adminId);
        }
        assertThat(authCalls).hasValue(0);
    }
    @Test
    void currentContentConflictDoesNotOverwriteReading() {
        String id = "TEST-conflict-" + UUID.randomUUID();
        page(id, "27 C");
        execute();
        command = command(UUID.randomUUID());
        page(id, "28 C");
        assertThat(execute().body()).containsEntry("outcome", "FAILED").containsEntry("safeErrorCode",
                "ITS_CONTENT_CONFLICT");
        assertThat(f.root.queryForObject("SELECT value FROM " + f.app + ".sensor_reading WHERE external_id=?",
                Double.class, id)).isEqualTo(27);
    }
    @Test
    void partialRunKeepsEarlierCommittedReadingAfterSecondWriteFailure() {
        String first = "TEST-partial-" + UUID.randomUUID(), second = "TEST-partial-" + UUID.randomUUID();
        providerBody = "{\"count\":2,\"value\":[" + observation(first, "27 C") + "," + observation(second, "28 C")
                + "]}";
        // Inject a real failure on the SECOND reading SQL; first observation has already committed.
        var inserts = new AtomicInteger();
        beforeReply = () -> s.trace.failAfter = q -> q.startsWith("insert ") && q.contains(".sensor_reading")
                && inserts.incrementAndGet() == 2;
        try {
            assertThatThrownBy(this::execute).isInstanceOf(SampleFailure.class);
        } finally {
            s.trace.reset();
        }
        assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app + ".sensor_reading WHERE external_id IN(?,?)",
                Long.class, first, second)).isEqualTo(1);
        assertThat((List<?>) read().get("items")).hasSize(1);
    }
    @Test
    void databaseDeferredDeadlineRollsBackReservationBeforeAnySend() throws Exception {
        Object admitted;
        try (var actor = f.admin()) {
            admitted = SampleTestSupport.admit(store, command);
            SampleTestSupport.start(store, admitted);
        }
        f.root.execute("ALTER TABLE duricare_iotlab_sample.operation DISABLE TRIGGER its_operation_guard");
        try {
            f.root.update(
                    "UPDATE duricare_iotlab_sample.operation SET created_at=n.t-interval '88 seconds',deadline_at=n.t+interval '2 seconds' FROM (SELECT clock_timestamp() AS t) n WHERE operation_id=?",
                    command.operationId());
        } finally {
            f.root.execute("ALTER TABLE duricare_iotlab_sample.operation ENABLE TRIGGER its_operation_guard");
        }
        s.trace.holdAfter = q -> q.startsWith("update duricare_iotlab_sample.operation set reserved_http");
        var executor = Executors.newSingleThreadExecutor();
        var attempt = executor.submit(() -> {
            try (var actor = f.admin()) {
                return SampleTestSupport.reserve(store, admitted);
            }
        });
        try {
            assertThat(s.trace.reached.await(2, TimeUnit.SECONDS)).isTrue();
            Thread.sleep(2200);
            s.trace.release.countDown();
            assertThatThrownBy(() -> attempt.get(3, TimeUnit.SECONDS)).hasCauseInstanceOf(SampleFailure.class);
        } finally {
            s.trace.reset();
            executor.shutdownNow();
        }
        assertThat(read()).containsEntry("state", "EXPIRED").containsEntry("httpReservations", 0);
        assertThat(authCalls).hasValue(0);
    }
    @Test
    void terminalSlotSuccessorKeepsAllOldItemsAndReceipt() {
        page("TEST-history-" + UUID.randomUUID(), "27 C");
        execute();
        UUID old = command.operationId();
        command = command(UUID.randomUUID());
        providerBody = "{\"count\":0,\"value\":[]}";
        execute();
        try (var actor = f.admin()) {
            assertThat(service.read(old)).containsEntry("outcome", "COMPLETED_SAMPLE");
            assertThat((List<?>) service.read(old).get("items")).hasSize(1);
        }
        assertThat(
                f.root.queryForObject("SELECT operation_id FROM duricare_iotlab_sample.active_slot WHERE mapping_id=?",
                        UUID.class, route.mapping()))
                .isEqualTo(command.operationId());
    }

    @Test
    void lostTerminalAcknowledgementRecoversTerminalWithoutCallingProvider() {
        beforeReply = () -> s.trace.failAfter = q -> {
            if (q.startsWith("update duricare_iotlab_sample.operation set state=?")) {
                s.trace.lostCommit.set(true);
            }
            return false;
        };
        try {
            assertThatThrownBy(this::execute).isInstanceOf(SampleFailure.class);
        } finally {
            s.trace.reset();
        }
        assertThat(read()).containsEntry("outcome", "EMPTY");
        assertThat(execute().status()).isEqualTo(200);
        assertThat(dataCalls).hasValue(1);
    }

    @Test
    void independentReplicaGatesCanSampleDifferentMappingsConcurrently() throws Exception {
        var firstTarget = target;
        var firstRoute = route;
        var firstCommand = command;
        target = f.target();
        route = s.unboundIot(target, SensorType.TEMPERATURE, "C", 11L);
        var binding = f.assign(target, route.stream());
        binding.putAll(ZoneSourceServiceTestAccess.map("mqttTopic", null, "mappingId", "" + route.mapping(),
                "expectedMappingVersion", "0", "expectedExternalSensorId", "11", "bindIfUnbound", true,
                "reactivatePolling", false));
        try (var actor = f.admin()) {
            f.service.command(f.command(binding));
        }
        route = new ZoneSourceProtocolSupport.Iot(route.stream(), route.mapping(), f.assignment(route.stream()));
        f.root.update(
                "UPDATE " + f.app
                        + ".iotlab_stream_mapping SET pending_from=NULL,pending_to=NULL,pending_end=NULL WHERE id=?",
                route.mapping());
        f.root.update(
                "UPDATE " + f.app
                        + ".iotlab_mapping_progress SET blocked_since=NULL,restart_from=NULL WHERE mapping_id=?",
                route.mapping());
        var otherCommand = command(UUID.randomUUID());
        target = firstTarget;
        route = firstRoute;
        command = firstCommand;
        var schema = new SourceSchemaCheck(f.db.jdbc(), f.factory.getObject());
        var replica = new SampleService(store, SampleTestSupport.transport(properties),
                f.proxy(new IdempotentReadingWriter(f.db.jdbc(), schema, new SourceIdentityProperties(true, false))),
                new IotLabExecutionGate());
        var arrived = new CountDownLatch(2);
        var release = new CountDownLatch(1);
        beforeReply = () -> {
            arrived.countDown();
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
        var executor = Executors.newFixedThreadPool(2);
        var one = executor.submit(this::execute);
        var two = executor.submit(() -> {
            try (var actor = f.admin()) {
                return replica.execute(otherCommand);
            }
        });
        try {
            assertThat(arrived.await(4, TimeUnit.SECONDS)).isTrue();
        } finally {
            release.countDown();
        }
        assertThat(one.get(5, TimeUnit.SECONDS).body()).containsEntry("outcome", "EMPTY");
        assertThat(two.get(5, TimeUnit.SECONDS).body()).containsEntry("outcome", "EMPTY");
        executor.shutdownNow();
        assertThat(dataCalls).hasValue(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"mappingId", "sourceStreamId", "assignmentId", "sensorId", "expectedAssignmentVersion",
            "zoneCode"})
    void everyTargetPinMismatchRefusesBeforeProvider(String field) {
        var changed = new TreeMap<>(command.body());
        changed.put(field, field.equals("zoneCode") ? "TEST-MISSING" : "9223372036854775807");
        var wrong = new SampleCodec.Command(command.operationId(), Collections.unmodifiableSortedMap(changed));
        try (var a = f.admin()) {
            assertThatThrownBy(() -> service.execute(wrong)).isInstanceOf(RuntimeException.class);
        }
        assertThat(authCalls).hasValue(0);
        assertThat(dataCalls).hasValue(0);
    }
    @Test
    void syntheticSystemIdentityCannotUseManualAuthority() {
        try (var a = f.users.withIdentity(new CurrentUserContext.Identity(f.email, Role.ADMIN, null, true))) {
            assertThatThrownBy(service::authorize).isInstanceOf(ForbiddenException.class);
        }
        assertThat(authCalls).hasValue(0);
    }
    @Test
    void sourceMovementWhileWaitingUsesFreshPostlockMembership() throws Exception {
        var hold = TestDatabaseGuard.connection();
        hold.setAutoCommit(false);
        try (var q = hold.prepareStatement("SELECT id FROM " + f.app + ".source_stream WHERE id=? FOR UPDATE")) {
            q.setLong(1, route.stream());
            q.executeQuery().close();
        }
        var executor = Executors.newSingleThreadExecutor();
        var request = executor.submit(this::execute);
        try {
            f.awaitDatabaseLock("source_stream");
            f.root.update("UPDATE " + f.app + ".zone SET code=? WHERE id=?", "TEST-MOVED-" + UUID.randomUUID(),
                    target.zone());
            hold.commit();
            assertThatThrownBy(() -> request.get(4, TimeUnit.SECONDS)).hasCauseInstanceOf(SampleFailure.class);
        } finally {
            hold.rollback();
            hold.close();
            executor.shutdownNow();
        }
        assertThat(authCalls).hasValue(0);
    }
    @Test
    void sameJvmLegacyGateContentionAbortsWithoutHttp() throws Exception {
        assertThat(gate.enter()).isTrue();
        var executor = Executors.newSingleThreadExecutor();
        try {
            assertThat(executor.submit(this::execute).get(4, TimeUnit.SECONDS).body()).containsEntry("outcome",
                    "ABORTED");
        } finally {
            gate.leave();
            executor.shutdownNow();
        }
        assertThat(authCalls).hasValue(0);
    }
    @Test
    void get404DuringUncommittedAdmissionDoesNotMeanRollback() throws Exception {
        s.trace.holdCommit.set(true);
        var executor = Executors.newSingleThreadExecutor();
        var request = executor.submit(this::execute);
        try {
            assertThat(s.trace.reached.await(2, TimeUnit.SECONDS)).isTrue();
            assertThatThrownBy(this::read).extracting("status").isEqualTo(404);
        } finally {
            s.trace.release.countDown();
        }
        assertThat(request.get(6, TimeUnit.SECONDS).body()).containsEntry("outcome", "EMPTY");
        executor.shutdownNow();
        s.trace.reset();
    }
    @ParameterizedTest
    @ValueSource(ints = {429, 500, 503})
    void rejectionCodesNeverRetryAndErrorBodiesArePrivate(int status) {
        providerStatus = status;
        providerBody = "TEST-PRIVATE-PROVIDER-BODY";
        var b = execute().body();
        assertThat(b).containsEntry("outcome", "FAILED");
        assertThat(ZoneSourceCodecTestAccess.JSON.writeValueAsString(b)).doesNotContain("TEST-PRIVATE-PROVIDER-BODY",
                "TEST-local-only", "claim_token", "mapping_snapshot");
        assertThat(dataCalls).hasValue(1);
    }
    @Test
    void networkTimeoutIsTerminalFailureWithoutRetry() {
        beforeReply = () -> {
            try {
                Thread.sleep(16000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
        assertThat(execute().body()).containsEntry("outcome", "FAILED").containsEntry("safeErrorCode",
                "ITS_PROVIDER_TIMEOUT");
        assertThat(dataCalls).hasValue(1);
    }
    @Test
    void mappingAndHealthRemainExactAfterSuccessfulSourceReading() {
        String before = f.root
                .queryForObject("SELECT jsonb_build_array((SELECT jsonb_agg(to_jsonb(m) ORDER BY id) FROM " + f.app
                        + ".iotlab_stream_mapping m),(SELECT jsonb_agg(to_jsonb(p) ORDER BY mapping_id) FROM " + f.app
                        + ".iotlab_mapping_progress p),(SELECT jsonb_agg(to_jsonb(h) ORDER BY mapping_id) FROM " + f.app
                        + ".iotlab_health_notification_state h))::text", String.class);
        long alerts = f.root.queryForObject("SELECT count(*) FROM " + f.app + ".alert", Long.class);
        page("TEST-unchanged-" + UUID.randomUUID(), "27 C");
        assertThat(execute().body()).containsEntry("outcome", "COMPLETED_SAMPLE");
        assertThat(f.root.queryForObject("SELECT jsonb_build_array((SELECT jsonb_agg(to_jsonb(m) ORDER BY id) FROM "
                + f.app + ".iotlab_stream_mapping m),(SELECT jsonb_agg(to_jsonb(p) ORDER BY mapping_id) FROM " + f.app
                + ".iotlab_mapping_progress p),(SELECT jsonb_agg(to_jsonb(h) ORDER BY mapping_id) FROM " + f.app
                + ".iotlab_health_notification_state h))::text", String.class)).isEqualTo(before);
        assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app + ".alert", Long.class)).isEqualTo(alerts);
    }
    @Test
    void actualDeferredReadingLedgerFailureRollsBackBoth() {
        String id = "TEST-deferred-" + UUID.randomUUID();
        page(id, "27 C");
        beforeReply = () -> {
            f.root.execute("CREATE FUNCTION " + f.app
                    + ".test_its_fail() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'TEST_DEFERRED_FAIL'; END $$");
            f.root.execute(
                    "CREATE CONSTRAINT TRIGGER test_its_fail AFTER INSERT ON duricare_iotlab_sample.item DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION "
                            + f.app + ".test_its_fail()");
        };
        try {
            assertThatThrownBy(this::execute).isInstanceOf(SampleFailure.class);
        } finally {
            f.root.execute("DROP TRIGGER IF EXISTS test_its_fail ON duricare_iotlab_sample.item");
            f.root.execute("DROP FUNCTION IF EXISTS " + f.app + ".test_its_fail()");
        }
        assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app + ".sensor_reading WHERE external_id=?",
                Long.class, id)).isZero();
        assertThat((List<?>) read().get("items")).isEmpty();
    }
    @Test
    void routeChangeBetweenRowsYieldsTruthfulPartial() throws Exception {
        String id = "TEST-before-change-" + UUID.randomUUID();
        providerBody = "{\"count\":2,\"value\":[" + observation(id, "27 C") + ","
                + observation("TEST-after-change-" + UUID.randomUUID(), "28 C") + "]}";
        var checks = new AtomicInteger();
        beforeReply = () -> s.trace.holdAfter = q -> q.startsWith("select id from " + f.app + ".app_user")
                && checks.incrementAndGet() == 7;
        var executor = Executors.newSingleThreadExecutor();
        var request = executor.submit(this::execute);
        try {
            assertThat(s.trace.reached.await(4, TimeUnit.SECONDS)).isTrue();
            f.root.update("UPDATE " + f.app + ".source_stream SET retired_at=clock_timestamp() WHERE id=?",
                    route.stream());
            s.trace.release.countDown();
            assertThat(request.get(5, TimeUnit.SECONDS).body()).containsEntry("outcome", "PARTIAL");
        } finally {
            s.trace.reset();
            executor.shutdownNow();
        }
        assertThat((List<?>) read().get("items")).hasSize(1);
    }
    @Test
    void mvcCodesRepresentPersistedOutcomesAndUnknownCommit() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new SampleController(service)).setControllerAdvice(new SampleAdvice())
                .build();
        var request = new TreeMap<String, Object>(command.body());
        request.put("operationId", command.operationId().toString());
        String body = ZoneSourceCodecTestAccess.JSON.writeValueAsString(request),
                path = "/api/v2/admin/iotlab/sample-operations";
        try (var actor = f.admin()) {
            mvc.perform(MockMvcRequestBuilders.post(path).contentType("application/json").content(body))
                    .andExpect(MockMvcResultMatchers.status().isCreated())
                    .andExpect(MockMvcResultMatchers.jsonPath("$.outcome").value("EMPTY"));
            mvc.perform(MockMvcRequestBuilders.post(path).contentType("application/json").content(body))
                    .andExpect(MockMvcResultMatchers.status().isOk());
            mvc.perform(MockMvcRequestBuilders.get(path + "/" + UUID.randomUUID()))
                    .andExpect(MockMvcResultMatchers.status().isNotFound());
            var missing = new TreeMap<String, Object>(request);
            missing.put("operationId", UUID.randomUUID().toString());
            missing.put("mappingId", "9223372036854775807");
            mvc.perform(MockMvcRequestBuilders.post(path).contentType("application/json")
                    .content(ZoneSourceCodecTestAccess.JSON.writeValueAsString(missing)))
                    .andExpect(MockMvcResultMatchers.status().isConflict())
                    .andExpect(MockMvcResultMatchers.jsonPath("$.code").value("ITS_TARGET_CHANGED"));
            request.put("reason", "TEST changed");
            mvc.perform(MockMvcRequestBuilders.post(path).contentType("application/json")
                    .content(ZoneSourceCodecTestAccess.JSON.writeValueAsString(request)))
                    .andExpect(MockMvcResultMatchers.status().isConflict());
        }
    }

    @Test
    void providerCountMustBeJavascriptSafeInteger() {
        providerBody = "{\"count\":9223372036854775807,\"value\":[]}";
        assertThat(execute().body()).containsEntry("outcome", "FAILED").containsEntry("safeErrorCode",
                "ITS_PROVIDER_RESPONSE_INVALID");
    }
    @Test
    void foreignActorReceipt404PrecedesDisabledFlagDisclosure() {
        execute();
        var other = s.account(Role.ADMIN, null);
        var disabled = configured(new SampleSettings(false, true), new SourceIdentityProperties(true, false),
                properties);
        try (var actor = s.identity(other)) {
            assertThatThrownBy(() -> disabled.read(command.operationId())).extracting("status").isEqualTo(404);
        }
        assertThat(dataCalls).hasValue(1);
    }
    void sessionZone(String zone) throws Exception {
        var held = new ArrayList<Connection>();
        try {
            for (int i = 0; i < 5; i++) {
                var c = f.ds.getConnection();
                held.add(c);
                try (var statement = c.createStatement()) {
                    statement.execute("SET TimeZone='" + zone + "'");
                }
            }
        } finally {
            for (var c : held) {
                c.close();
            }
        }
    }
    @Test
    void transactionLocalUtcMakesSnapshotsStableAcrossPooledSessionZones() throws Exception {
        sessionZone("Pacific/Honolulu");
        try {
            page("TEST-UTC-" + UUID.randomUUID(), "27 C");
            assertThat(execute().body()).containsEntry("outcome", "COMPLETED_SAMPLE");
            sessionZone("Asia/Bangkok");
            assertThat(read()).containsEntry("outcome", "COMPLETED_SAMPLE");
        } finally {
            sessionZone("UTC");
        }
    }

    @Test
    void repeatedProviderRowWithinRunIsValidatedAndCountedOnce() {
        String id = "TEST-repeat-" + UUID.randomUUID();
        providerBody = "{\"count\":2,\"value\":[" + observation(id, "27 C") + "," + observation(id, "27.0 C") + "]}";
        var b = execute().body();
        assertThat(b).containsEntry("outcome", "COMPLETED_SAMPLE");
        assertThat((Map<String, Object>) b.get("statistics")).containsEntry("candidate", 2).containsEntry("inserted",
                1);
        assertThat((List<?>) b.get("items")).hasSize(1);
    }
    @Test
    void repeatedProviderIdWithChangedContentIsPartialWithoutOverwrite() {
        String id = "TEST-repeat-conflict-" + UUID.randomUUID();
        providerBody = "{\"count\":2,\"value\":[" + observation(id, "27 C") + "," + observation(id, "28 C") + "]}";
        var b = execute().body();
        assertThat(b).containsEntry("outcome", "PARTIAL").containsEntry("safeErrorCode", "ITS_CONTENT_CONFLICT");
        assertThat((List<?>) b.get("items")).hasSize(1);
        assertThat(f.root.queryForObject("SELECT value FROM " + f.app + ".sensor_reading WHERE external_id=?",
                Double.class, id)).isEqualTo(27);
    }

    @ParameterizedTest
    @ValueSource(strings = {"history", "future"})
    void databaseAdmissionRejectsOutsideThirtyDaysOrFuture(String side) {
        var b = new TreeMap<>(command.body());
        var n = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        var from = side.equals("history") ? n.minus(Duration.ofDays(31)) : n.plusSeconds(60);
        var fmt = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);
        b.put("from", fmt.format(from));
        b.put("to", fmt.format(from.plusSeconds(60)));
        var invalid = new SampleCodec.Command(command.operationId(), Collections.unmodifiableSortedMap(b));
        try (var actor = f.admin()) {
            assertThatThrownBy(() -> service.execute(invalid)).extracting("code").isEqualTo("ITS_WINDOW_INVALID");
        }
        assertThat(authCalls).hasValue(0);
        assertThat(f.root.queryForObject("SELECT count(*) FROM duricare_iotlab_sample.operation WHERE operation_id=?",
                Long.class, command.operationId())).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"pending_from", "pending_to", "pending_end", "restart_from"})
    void edgeEveryPendingOrRestartFieldRefuses(String field) {
        if (field.equals("restart_from")) {
            f.root.update(
                    "UPDATE " + f.app
                            + ".iotlab_mapping_progress SET restart_from=clock_timestamp() WHERE mapping_id=?",
                    route.mapping());
        } else {
            f.root.update("UPDATE " + f.app + ".iotlab_stream_mapping SET " + field + "=clock_timestamp() WHERE id=?",
                    route.mapping());
        }
        try (var actor = f.admin()) {
            assertThatThrownBy(() -> service.execute(command)).extracting("code").isEqualTo("ITS_PENDING_OR_BLOCKED");
        }
        assertThat(dataCalls).hasValue(0);
    }
    @ParameterizedTest
    @ValueSource(strings = {"source_provider", "source_node"})
    void edgeRetiredParentRefusesBeforeProvider(String table) {
        String column = table.equals("source_provider") ? "provider_id" : "node_id";
        long id = f.root.queryForObject("SELECT " + column + " FROM " + f.app + ".source_stream WHERE id=?", Long.class,
                route.stream());
        f.root.update("UPDATE " + f.app + "." + table + " SET retired_at=clock_timestamp() WHERE id=?", id);
        try (var actor = f.admin()) {
            assertThatThrownBy(() -> service.execute(command)).isInstanceOf(SampleFailure.class);
        }
        assertThat(authCalls).hasValue(0);
    }
    @ParameterizedTest
    @ValueSource(strings = {"unit", "unbound", "mqtt"})
    void edgeUnboundWrongUnitOrMqttReferenceCannotBorrowMapping(String kind) {
        var b = new TreeMap<>(command.body());
        if (kind.equals("unit")) {
            f.root.update("UPDATE " + f.app + ".sensor SET unit='%' WHERE id=?", target.sensor());
        }
        if (kind.equals("unbound")) {
            var unbound = s.unboundIot(target);
            b.put("mappingId", "" + unbound.mapping());
            b.put("expectedMappingVersion", "0");
            b.put("sourceStreamId", "" + unbound.stream());
        }
        if (kind.equals("mqtt")) {
            b.put("sourceStreamId", "" + target.stream());
        }
        var invalid = new SampleCodec.Command(command.operationId(), Collections.unmodifiableSortedMap(b));
        try (var actor = f.admin()) {
            assertThatThrownBy(() -> service.execute(invalid)).isInstanceOf(SampleFailure.class);
        }
        assertThat(authCalls).hasValue(0);
    }
    @Test
    void edgeLostReservationAcknowledgementCannotSendFollowingAuthentication() {
        unauthorizedOnce = true;
        beforeReply = () -> s.trace.lostCommit.set(true);
        try {
            assertThatThrownBy(this::execute).isInstanceOf(SampleFailure.class).extracting("code")
                    .isEqualTo("ITS_STORE_UNAVAILABLE");
        } finally {
            s.trace.reset();
        }
        assertThat(authCalls).hasValue(1);
        assertThat(dataCalls).hasValue(1);
        assertThat(read()).containsEntry("httpReservations", 3);
        assertThat(execute().status()).isEqualTo(202);
        assertThat(authCalls).hasValue(1);
    }
    @ParameterizedTest
    @ValueSource(strings = {"stream", "id", "long-id", "control-id", "text", "nan", "infinity", "time", "window",
            "unit"})
    void edgeProviderEligibilityCannotCreateReading(String kind) {
        var row = new LinkedHashMap<String, Object>(Map.of("dataStreamId", rawStream(), "id",
                "TEST-invalid-" + UUID.randomUUID(), "result", "27 C", "resultTime", observed()));
        switch (kind) {
            case "stream" -> row.put("dataStreamId", "9223372036854775807");
            case "id" -> row.remove("id");
            case "long-id" -> row.put("id", "x".repeat(256));
            case "control-id" -> row.put("id", "TEST\nX");
            case "text" -> row.put("result", "dry");
            case "nan" -> row.put("result", "NaN C");
            case "infinity" -> row.put("result", "Infinity C");
            case "time" -> row.put("resultTime", "today");
            case "window" -> row.put("resultTime", command.to().plusSeconds(1).toString());
            case "unit" -> row.put("result", "27 mg/kg");
        }
        providerBody = ZoneSourceCodecTestAccess.JSON.writeValueAsString(Map.of("count", 1, "value", List.of(row)));
        var b = execute().body();
        assertThat(b).containsEntry("outcome", "FAILED");
        assertThat(((Map<String, Object>) b.get("statistics"))).containsEntry("inserted", 0);
        assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app + ".sensor_reading WHERE source_stream_id=?",
                Long.class, route.stream())).isZero();
    }
    @Test
    void edgeLateFetchedDataIsDiscardedAtDatabaseDeadline() {
        page("TEST-late-" + UUID.randomUUID(), "27 C");
        beforeReply = () -> {
            f.root.execute("ALTER TABLE duricare_iotlab_sample.operation DISABLE TRIGGER its_operation_guard");
            try {
                f.root.update(
                        "UPDATE duricare_iotlab_sample.operation SET created_at=n.t-interval '91 seconds',deadline_at=n.t-interval '1 second' FROM (SELECT clock_timestamp() AS t) n WHERE operation_id=?",
                        command.operationId());
            } finally {
                f.root.execute("ALTER TABLE duricare_iotlab_sample.operation ENABLE TRIGGER its_operation_guard");
            }
        };
        assertThat(execute().body()).containsEntry("state", "EXPIRED").containsEntry("outcome", "EXPIRED");
        assertThat((List<?>) read().get("items")).isEmpty();
        assertThat(dataCalls).hasValue(1);
    }
    @ParameterizedTest
    @ValueSource(strings = {"mapping", "assignment", "claim", "actor", "run", "transaction"})
    void edgeEvenTestOnlyReflectivePermitForgeryIsFenced(String kind) throws Exception {
        var schema = new SourceSchemaCheck(f.db.jdbc(), f.factory.getObject());
        var w = f.proxy(new IdempotentReadingWriter(f.db.jdbc(), schema, new SourceIdentityProperties(true, false)));
        try (var actor = f.admin()) {
            Object a = SampleTestSupport.admit(store, command);
            SampleTestSupport.start(store, a);
            SampleTestSupport.reserve(store, a);
            SampleTestSupport.reserve(store, a);
            SampleTestSupport.page(store, a, 1);
            Object permit = SampleTestSupport.permit(store, a, kind);
            assertThatThrownBy(
                    () -> SampleTestSupport.writeWithPermit(store, w, a, permit, kind, !kind.equals("transaction")))
                    .isInstanceOf(RuntimeException.class);
        }
        assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app + ".sensor_reading WHERE source_stream_id=?",
                Long.class, route.stream())).isZero();
        assertThat((List<?>) read().get("items")).isEmpty();
    }
    @Test
    void edgeProviderBodyIsAbsentFromCapturedLogsAndReceipt() {
        var logger = (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        var appender = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        appender.setContext(logger.getLoggerContext());
        appender.start();
        logger.addAppender(appender);
        String marker = "TEST-PRIVATE-PROVIDER-SECRET-" + UUID.randomUUID();
        providerStatus = 503;
        providerBody = marker;
        try {
            var result = execute();
            assertThat(ZoneSourceCodecTestAccess.JSON.writeValueAsString(result.body())).doesNotContain(marker,
                    "TEST-local-only", "claim_token");
            assertThat(appender.list.stream().map(ch.qos.logback.classic.spi.ILoggingEvent::getFormattedMessage)
                    .toList().toString()).doesNotContain(marker, "TEST-local-only");
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }
    @ParameterizedTest
    @ValueSource(strings = {"mapping-version", "assignment-close", "provider-retired", "demoted"})
    void edgeBetweenFetchAndWriteChangesFenceRemainingWork(String kind) {
        page("TEST-change-" + UUID.randomUUID(), "27 C");
        beforeReply = () -> {
            switch (kind) {
                case "mapping-version" -> f.root.update(
                        "UPDATE " + f.app + ".iotlab_stream_mapping SET version=version+1 WHERE id=?", route.mapping());
                case "assignment-close" -> f.root.update(
                        "UPDATE " + f.app + ".source_assignment SET effective_to=clock_timestamp() WHERE id=?",
                        route.assignment());
                case "provider-retired" -> f.root.update("UPDATE " + f.app
                        + ".source_provider SET retired_at=clock_timestamp() WHERE id=(SELECT provider_id FROM " + f.app
                        + ".source_stream WHERE id=?)", route.stream());
                case "demoted" ->
                    f.root.update("UPDATE " + f.app + ".app_user SET role='EXPERT' WHERE id=?", f.adminId);
            }
        };
        try {
            if (kind.equals("demoted")) {
                assertThatThrownBy(this::execute).isInstanceOf(ForbiddenException.class);
            } else {
                assertThat(execute().body()).containsEntry("outcome", "ABORTED");
            }
        } finally {
            f.root.update("UPDATE " + f.app + ".app_user SET role='ADMIN' WHERE id=?", f.adminId);
        }
        assertThat((List<?>) read().get("items")).isEmpty();
    }
    @Test
    void edgePruningLegacyRunLogsDoesNotDeleteSampleHistory() {
        page("TEST-retain-" + UUID.randomUUID(), "27 C");
        execute();
        var before = read();
        var repos = new JpaRepositoryFactory(f.em);
        var logs = f.proxy(new IotLabRunLogService(repos.getRepository(IotLabRunLogRepository.class),
                new ObjectMapper(), Clock.systemUTC()));
        var id = new TransactionTemplate(f.manager)
                .execute(tx -> logs.begin(Instant.now().minus(Duration.ofDays(40)), IotLabRunTrigger.SCHEDULED));
        logs.prune();
        assertThat(
                f.root.queryForObject("SELECT count(*) FROM " + f.app + ".iotlab_run_log WHERE id=?", Long.class, id))
                .isZero();
        assertThat(read()).isEqualTo(before);
    }
}
