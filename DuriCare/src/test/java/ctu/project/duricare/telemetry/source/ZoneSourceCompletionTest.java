package ctu.project.duricare.telemetry.source;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.eclipse.paho.client.mqttv3.MqttMessage;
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
import org.mockito.AdditionalAnswers;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.MapPropertySource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.mock.web.MockServletContext;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;

import ctu.project.duricare.alerting.service.HardAlertRuleEngine;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.layout.config.FarmVisualSettings;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.platform.config.ApiHistoryLimits;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.iotlab.client.IotLabClient;
import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;
import ctu.project.duricare.telemetry.iotlab.controller.IotLabAdminController;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabStreamMapping;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabMappingProgressRepository;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabStreamMappingRepository;
import ctu.project.duricare.telemetry.iotlab.service.IIotLabRunLogService;
import ctu.project.duricare.telemetry.iotlab.service.IotLabAcquisitionBridge;
import ctu.project.duricare.telemetry.iotlab.service.IotLabExecutionGate;
import ctu.project.duricare.telemetry.iotlab.service.IotLabMappingService;
import ctu.project.duricare.telemetry.iotlab.worker.IotLabPoller;
import ctu.project.duricare.telemetry.mqtt.client.MqttMessageListener;
import ctu.project.duricare.telemetry.mqtt.service.MqttIdentityAdapter;
import ctu.project.duricare.telemetry.mqtt.service.MqttRoutingValidator;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;
import ctu.project.duricare.telemetry.repository.SensorRepository;
import ctu.project.duricare.telemetry.service.SensorIngestService;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.controller.SourceDiscoveryController;
import ctu.project.duricare.telemetry.source.controller.ZoneSourceController;
import ctu.project.duricare.telemetry.source.entity.SourceStream;
import ctu.project.duricare.telemetry.source.exception.ZoneSourceFailure;
import ctu.project.duricare.telemetry.source.repository.SourceAssignmentRepository;
import ctu.project.duricare.telemetry.source.repository.SourceDiscoveryRepository;
import ctu.project.duricare.telemetry.source.repository.SourceNodeRepository;
import ctu.project.duricare.telemetry.source.repository.SourceProviderRepository;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;
import ctu.project.duricare.telemetry.source.repository.SourceStreamRepository;
import ctu.project.duricare.telemetry.source.service.IdempotentReadingWriter;
import ctu.project.duricare.telemetry.source.service.SourceDiscoveryService;
import ctu.project.duricare.telemetry.source.service.SourceReadingQueryService;
import ctu.project.duricare.telemetry.source.service.ZoneSourceCodec;
import ctu.project.duricare.telemetry.source.service.ZoneSourceCodecTestAccess;
import ctu.project.duricare.telemetry.source.service.ZoneSourceService;
import ctu.project.duricare.telemetry.source.service.ZoneSourceServiceTestAccess;
import ctu.project.duricare.testing.IsolatedDatabaseTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.filter;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyDouble;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.isNotNull;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.startsWith;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

/** Completion of composite clauses against real PG/JPA/security; no real provider or broker. */
@IsolatedDatabaseTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ZoneSourceCompletionTest {
    ZoneSourceProtocolHttpTest h;
    ZoneSourceProtocolSupport s;
    ZoneSourceProtocolSupport.Fixture f;
    JpaRepositoryFactory repos;
    SourceDiscoveryService discovery;
    IotLabClient client;
    IotLabPoller poller;
    @Configuration
    @Import({SourceDiscoveryController.class, ZoneSourceController.class, IotLabAdminController.class})
    static class Extra {
    }
    @BeforeAll
    void start() throws Exception {
        h = new ZoneSourceProtocolHttpTest();
        h.start();
        s = h.s;
        f = h.f;
        repos = new JpaRepositoryFactory(f.em);
    }
    @AfterAll
    void stop() {
        h.stop();
    }
    @BeforeEach
    void reset() {
        s.trace.reset();
        web();
    }
    @AfterEach
    void evidence(TestInfo info) throws Exception {
        s.save("completion-" + info.getDisplayName());
        s.trace.reset();
    }
    void web() {
        if (h.context != null) {
            h.context.close();
        }
        var c = new AnnotationConfigWebApplicationContext();
        h.context = c;
        c.setServletContext(new MockServletContext());
        c.getEnvironment().getPropertySources()
                .addFirst(new MapPropertySource("test", Map.of("jwt.secret", "A".repeat(43) + "=",
                        "cors.allowed-origins", "http://localhost:5199", "auth.csrf-cookie-secure", "false")));
        var sourceSchema = new SourceSchemaCheck(f.db.jdbc(), f.factory.getObject());
        discovery = new SourceDiscoveryService(new SourceDiscoveryRepository(f.db.jdbc()), f.users,
                new FarmVisualSettings(true), new SourceIdentityProperties(true, false), sourceSchema,
                new MqttRoutingValidator("durian/+/sensors"));
        var reads = f.proxy(new SourceReadingQueryService(repos.getRepository(SensorReadingRepository.class),
                repos.getRepository(SourceStreamRepository.class),
                repos.getRepository(SourceAssignmentRepository.class), repos.getRepository(ZoneRepository.class),
                f.users, new ApiHistoryLimits(30, 20000, 100, 500)));
        client = mock(IotLabClient.class);
        poller = mock(IotLabPoller.class);
        var props = new IotLabProperties();
        var runlog = mock(IIotLabRunLogService.class);
        var mappings = new IotLabMappingService(repos.getRepository(IotLabStreamMappingRepository.class),
                repos.getRepository(ZoneRepository.class), repos.getRepository(SensorRepository.class), f.users, client,
                new IotLabExecutionGate(), f.manager, repos.getRepository(IotLabMappingProgressRepository.class), props,
                f.clock, repos.getRepository(UserRepository.class), runlog);
        c.addBeanFactoryPostProcessor(b -> {
            b.registerSingleton("sourceService", f.service);
            b.registerSingleton("sourceReader", f.reader);
            b.registerSingleton("users", repos.getRepository(UserRepository.class));
            b.registerSingleton("discovery", discovery);
            b.registerSingleton("sourceReadingQueryService", reads);
            b.registerSingleton("mappings", mappings);
            b.registerSingleton("poller", poller);
            b.registerSingleton("properties", props);
            b.registerSingleton("runLog", runlog);
            b.registerSingleton("iotLabClock", f.clock);
        });
        c.register(ZoneSourceProtocolHttpTest.Web.class, Extra.class);
        c.refresh();
        h.jwt = c.getBean(JwtService.class);
        h.mvc = webAppContextSetup(c).apply(springSecurity()).build();
    }
    Map<String, Object> history(ZoneSourceIntegrationTest.Target t, int limit, String after) throws Exception {
        return ZoneSourceCodecTestAccess.JSON.readValue(h.mvc
                .perform(get(h.history(t, t.sensor()) + "&limit=" + limit + "&afterAssignmentId=" + after)
                        .header("Authorization", "Bearer " + h.admin()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray(), Map.class);
    }
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> items(Map<String, Object> body) {
        return (List<Map<String, Object>>) body.get("items");
    }
    IdempotentReadingWriter writer() {
        return f.proxy(new IdempotentReadingWriter(f.db.jdbc(),
                new SourceSchemaCheck(f.db.jdbc(), f.factory.getObject()), new SourceIdentityProperties(true, false)));
    }
    Sensor sensor(long id) {
        return new TransactionTemplate(f.manager).execute(tx -> {
            var a = f.em.find(Sensor.class, id);
            a.getZone().getCode();
            return a;
        });
    }
    long addSensor(ZoneSourceIntegrationTest.Target t, SensorType type) {
        return new TransactionTemplate(f.manager).execute(tx -> {
            var a = new Sensor();
            a.setZone(f.em.find(Zone.class, t.zone()));
            a.setType(type);
            a.setUnit(type == SensorType.TEMPERATURE ? "C" : "%");
            f.em.persist(a);
            f.em.flush();
            return a.getId();
        });
    }
    MqttMessageListener listener(SourceAssignmentRepository assignments, MqttIdentityAdapter supplied) {
        var actual = repos.getRepository(SensorReadingRepository.class);
        var readings = mock(SensorReadingRepository.class, AdditionalAnswers.delegatesTo(actual));
        doAnswer(call -> new TransactionTemplate(f.manager).execute(tx -> actual.save(call.getArgument(0))))
                .when(readings).save(any(SensorReading.class));
        var identity = supplied != null
                ? supplied
                : new MqttIdentityAdapter(new SourceIdentityProperties(true, false), assignments, writer(), readings);
        return new MqttMessageListener(new SensorIngestService(repos.getRepository(ZoneRepository.class),
                repos.getRepository(SensorRepository.class), readings, mock(HardAlertRuleEngine.class), identity),
                new MqttRoutingValidator("durian/+/sensors"));
    }
    MqttMessage message(String zone) {
        return new MqttMessage(("{\"zone\":\"" + zone + "\",\"temperature\":27,\"humidity\":60,\"soil_moisture\":50}")
                .getBytes(StandardCharsets.UTF_8));
    }
    @Test
    void ownerEveryExistingDiagnosticReadAndNewReadsAreScoped200() throws Exception {
        var t = f.target();
        try (var a = f.admin()) {
            f.service.command(f.command(f.assign(t, t.stream())));
        }
        listener(repos.getRepository(SourceAssignmentRepository.class), null)
                .messageArrived("durian/" + t.code() + "/sensors", message(t.code()));
        String owner = h.token(s.account(Role.OWNER, t.farm()));
        for (String path : List.of(h.statusPath(t), h.history(t, t.sensor()), "/api/v2/zones/" + t.code() + "/sources",
                "/api/v2/zones/" + t.code() + "/sensors/TEMPERATURE/readings?streamId=" + t.stream(),
                "/api/v2/zones/" + t.code() + "/sensors/TEMPERATURE/latest?streamId=" + t.stream())) {
            h.mvc.perform(get(path).header("Authorization", "Bearer " + owner)).andExpect(status().isOk());
        }
    }
    @Test
    void closedAssignmentLookupUsesExactStreamVersionAcrossPagesNeverLastItem() throws Exception {
        var t = f.target();
        var i = s.iot(t, false);
        long mqtt;
        try (var a = f.admin()) {
            f.service.command(f.command(f.assign(t, t.stream())));
            mqtt = f.assignment(t.stream());
            f.service.command(f.command(s.disable(t, t.stream(), mqtt, 1)));
            f.service.command(f.command(s.disable(t, i.stream(), i.assignment(), 1)));
            long extra = f.second(t, true);
            f.service.command(f.command(f.assign(t, extra)));
        }
        try (var a = f.admin()) {
            var detail = discovery.detail("" + t.stream(), Map.of());
            assertThat(detail.currentAssignment()).isNull();
            assertThat(detail.latestAssignmentVersion()).isEqualTo(1);
        }
        String after = "0";
        Map<String, Object> found = null;
        int pages = 0;
        do {
            var page = history(t, 1, after);
            pages++;
            for (var row : items(page)) {
                if (row.get("streamId").equals("" + t.stream()) && row.get("version").equals("1")) {
                    found = row;
                }
            }
            after = (String) ((Map<?, ?>) page.get("page")).get("nextAfterAssignmentId");
        } while (after != null);
        assertThat(pages).isGreaterThanOrEqualTo(3);
        assertThat(found).isNotNull().containsEntry("assignmentId", "" + mqtt);
        assertThat(found.get("effectiveTo")).isNotNull();
        var reopen = f.assign(t, t.stream());
        reopen.putAll(ZoneSourceServiceTestAccess.map("newExpectedVersion", found.get("version"),
                "expectedCurrentAssignmentId", found.get("assignmentId"), "expectedCurrentState", "CLOSED"));
        // Another eligible MQTT route is open, so close it explicitly before reopening the selected old route.
        try (var a = f.admin()) {
            var current = f.db.jdbc().queryForMap("SELECT source_stream_id,id,version FROM " + f.app
                    + ".source_assignment WHERE sensor_id=? AND effective_to IS NULL", t.sensor());
            f.service.command(f.command(s.disable(t, ((Number) current.get("source_stream_id")).longValue(),
                    ((Number) current.get("id")).longValue(), ((Number) current.get("version")).longValue())));
            assertThat(f.service.command(f.command(reopen)).replayed()).isFalse();
        }
    }
    @Test
    void unsignedMqttAfterDisableUsesLegacyUnknownProvenanceAndNoDeviceControl() throws Exception {
        var t = f.target();
        try (var a = f.admin()) {
            f.service.command(f.command(f.assign(t, t.stream())));
            var result = f.service.command(f.command(s.disable(t, t.stream(), f.assignment(t.stream()), 1)));
            assertThat(result.receipt().toString()).contains("deviceOrBrokerStopped=false",
                    "legacyMqttMayContinue=true");
        }
        listener(repos.getRepository(SourceAssignmentRepository.class), null)
                .messageArrived("durian/" + t.code() + "/sensors", message(t.code()));
        var rows = f.root.queryForList("SELECT identity_version,source_assignment_id,source_stream_id,source FROM "
                + f.app + ".sensor_reading WHERE sensor_id=?", t.sensor());
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).containsEntry("identity_version", 0).containsEntry("source_assignment_id", null)
                .containsEntry("source_stream_id", null);
    }
    @Test
    void mqttLookupCloseBarrierRejectsStaleInsertWithoutLegacyFallbackOrRawLog() throws Exception {
        var t = f.target();
        try (var a = f.admin()) {
            f.service.command(f.command(f.assign(t, t.stream())));
        }
        var a = mock(SourceAssignmentRepository.class);
        var reached = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var real = repos.getRepository(SourceAssignmentRepository.class);
        when(a.findLegacyMqttRoute(anyString(), anyLong())).thenAnswer(call -> {
            var rows = real.findLegacyMqttRoute(call.getArgument(0), call.getArgument(1));
            reached.countDown();
            assertThat(release.await(4, TimeUnit.SECONDS)).isTrue();
            return rows;
        });
        var logger = (Logger) LoggerFactory.getLogger(MqttMessageListener.class);
        var logs = new ListAppender<ILoggingEvent>();
        logs.start();
        logger.addAppender(logs);
        var pool = Executors.newSingleThreadExecutor();
        try {
            var l = listener(a, null);
            var work = pool.submit(() -> l.messageArrived("durian/" + t.code() + "/sensors", message(t.code())));
            assertThat(reached.await(5, TimeUnit.SECONDS)).isTrue();
            try (var actor = f.admin()) {
                f.service.command(f.command(s.disable(t, t.stream(), f.assignment(t.stream()), 1)));
            }
            release.countDown();
            work.get(5, TimeUnit.SECONDS);
            assertThat(f.root.queryForObject("SELECT count(*) FROM " + f.app + ".sensor_reading WHERE sensor_id=?",
                    Long.class, t.sensor())).isZero();
            assertThat(logs.list.stream().map(ILoggingEvent::getFormattedMessage))
                    .contains("MQTT message processing failed (details redacted)")
                    .allMatch(v -> !v.contains(t.code()) && !v.contains("27") && !v.contains("select "));
        } finally {
            release.countDown();
            pool.shutdownNow();
            logger.detachAppender(logs);
        }
    }
    @Test
    void unsignedThreeMetricMessageCanStraddleSwitchWithHonestIndependentRows() throws Exception {
        var t = f.target();
        long humidity = addSensor(t, SensorType.HUMIDITY), soil = addSensor(t, SensorType.SOIL_MOISTURE);
        long hs = new TransactionTemplate(f.manager).execute(tx -> {
            var x = new SourceStream();
            x.setProviderId(t.provider());
            x.setExternalNamespace("TOPIC:durian/" + t.code() + "/sensors");
            x.setExternalId("TEST-H-" + UUID.randomUUID());
            x.setSensorType(SensorType.HUMIDITY);
            x.setCreatedAt(f.clock.instant());
            f.em.persist(x);
            f.em.flush();
            return x.getId();
        });
        var ht = new ZoneSourceIntegrationTest.Target(t.farm(), t.zone(), humidity, t.code(), t.provider(), hs);
        try (var a = f.admin()) {
            f.service.command(f.command(f.assign(t, t.stream())));
            var r = f.assign(ht, hs);
            r.put("expectedUnit", "%");
            f.service.command(f.command(r));
        }
        var adapter = spy(new MqttIdentityAdapter(new SourceIdentityProperties(true, false),
                repos.getRepository(SourceAssignmentRepository.class), writer(),
                repos.getRepository(SensorReadingRepository.class)));
        var first = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(call -> {
            var result = call.callRealMethod();
            if (((Sensor) call.getArgument(1)).getId().equals(t.sensor())) {
                first.countDown();
                assertThat(release.await(4, TimeUnit.SECONDS)).isTrue();
            }
            return result;
        }).when(adapter).ingest(anyString(), any(), anyDouble(), any());
        var pool = Executors.newSingleThreadExecutor();
        try {
            var l = listener(null, adapter);
            var work = pool.submit(() -> l.messageArrived("durian/" + t.code() + "/sensors", message(t.code())));
            assertThat(first.await(5, TimeUnit.SECONDS)).isTrue();
            try (var actor = f.admin()) {
                f.service.command(f.command(s.disable(ht, hs, f.assignment(hs), 1)));
            }
            release.countDown();
            work.get(5, TimeUnit.SECONDS);
            var rows = f.root.queryForList(
                    "SELECT sensor_id,identity_version,source_assignment_id FROM " + f.app
                            + ".sensor_reading WHERE sensor_id IN (?,?,?) ORDER BY sensor_id",
                    t.sensor(), humidity, soil);
            assertThat(rows).hasSize(3);
            assertThat(rows.get(0)).containsEntry("identity_version", 1);
            assertThat(rows.get(1)).containsEntry("identity_version", 0).containsEntry("source_assignment_id", null);
            assertThat(rows.get(2)).containsEntry("identity_version", 0);
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }
    @Test
    void closeAuditIsExactOnceAndLegacyClosureRemainsUnavailable() throws Exception {
        var t = f.target();
        Map<String, Object> disable;
        long id;
        try (var a = f.admin()) {
            f.service.command(f.command(f.assign(t, t.stream())));
            id = f.assignment(t.stream());
            disable = s.disable(t, t.stream(), id, 1);
            f.service.command(f.command(disable));
            f.service.command(f.command(disable));
        }
        var row = items(history(t, 100, "0")).get(0);
        assertThat(((Map<?, ?>) row.get("closeAudit")).get("status")).isEqualTo("RECORDED");
        String text = ZoneSourceCodecTestAccess.JSON.writeValueAsString(row);
        assertThat(text).contains(disable.get("operationId").toString(), disable.get("reason").toString());
        try (var a = f.admin()) {
            var r = f.assign(t, t.stream());
            r.putAll(ZoneSourceServiceTestAccess.map("newExpectedVersion", "1", "expectedCurrentState", "CLOSED",
                    "expectedCurrentAssignmentId", "" + id));
            f.service.command(f.command(r));
            f.routing.disable(t.stream(), 2);
        }
        row = items(history(t, 100, "0")).stream().filter(r -> r.get("version").equals("2")).findFirst().orElseThrow();
        assertThat(((Map<?, ?>) row.get("closeAudit")).get("status")).isEqualTo("UNAVAILABLE");
    }
    @Test
    void actorRoleChangesAreRecheckedAndOtherAdminUuidIsIndependent() throws Exception {
        var t = f.target();
        var request = s.node(t);
        var command = f.command(request);
        try (var a = f.admin()) {
            f.service.command(command);
        }
        var other = s.account(Role.ADMIN, null);
        String first = h.admin(), otherToken = h.token(other);
        h.mvc.perform(get("/api/v2/admin/source-operations/" + command.operationId()).header("Authorization",
                "Bearer " + otherToken)).andExpect(status().isNotFound());
        // UUID is actor-scoped: different ADMIN may use same UUID, but cannot replay the foreign result.
        var changed = new LinkedHashMap<>(request);
        changed.put("externalId", "TEST-other-admin-" + UUID.randomUUID());
        h.post(changed, otherToken, 201);
        try (var a = s.identity(other)) {
            assertThat(f.service.operation(command.operationId()).toString())
                    .doesNotContain(request.get("externalId").toString());
        }
        f.root.update("UPDATE " + f.app + ".app_user SET role='EXPERT' WHERE id=?", f.adminId);
        try {
            for (String path : List.of("/api/v2/admin/source-operations/" + command.operationId(),
                    "/api/v2/admin/source-nodes?providerId=" + t.provider())) {
                h.mvc.perform(get(path).header("Authorization", "Bearer " + first))
                        .andExpect(status().isUnauthorized());
            }
            try (var a = f.admin()) {
                assertThatThrownBy(() -> f.service.operation(command.operationId()))
                        .isInstanceOf(ForbiddenException.class);
                assertThatThrownBy(() -> f.service.command(command)).isInstanceOf(ForbiddenException.class);
            }
        } finally {
            f.root.update("UPDATE " + f.app + ".app_user SET role='ADMIN' WHERE id=?", f.adminId);
        }
    }
    @ParameterizedTest
    @ValueSource(strings = {"source_provider", "source_node", "source_stream"})
    void retiredParentsCloseOnceAndDatabaseForbidsHistoryMutation(String table) throws Exception {
        var t = f.target();
        var i = s.iot(t, false);
        long id = table.equals("source_provider")
                ? f.root.queryForObject("SELECT provider_id FROM " + f.app + ".source_stream WHERE id=?", Long.class,
                        i.stream())
                : table.equals("source_node")
                        ? f.root.queryForObject("SELECT node_id FROM " + f.app + ".source_stream WHERE id=?",
                                Long.class, i.stream())
                        : i.stream();
        f.root.update("UPDATE " + f.app + "." + table + " SET retired_at=clock_timestamp() WHERE id=?", id);
        try (var a = f.admin()) {
            var c = f.command(s.disable(t, i.stream(), i.assignment(), 1));
            f.service.command(c);
            assertThat(f.service.command(c).replayed()).isTrue();
        }
        String state = s.state();
        for (String sql : List.of("DELETE FROM " + f.app + ".source_assignment WHERE id=" + i.assignment(),
                "UPDATE " + f.app + ".source_assignment SET effective_to=NULL WHERE id=" + i.assignment(),
                "UPDATE " + f.app + ".source_assignment SET reason='FORGED' WHERE id=" + i.assignment())) {
            assertThatThrownBy(() -> f.root.execute(sql)).isInstanceOf(DataAccessException.class);
        }
        assertThat(s.state()).isEqualTo(state);
    }
    @Test
    void nodeSuccessStreamFailureRecoveryNeverDeletesOrTreatsLookalikeAsSuccess() {
        var t = f.target();
        Map<String, Object> n = s.node(t);
        n.put("nodeKind", "DEVICE");
        Map<String, Object> receipt;
        try (var a = f.admin()) {
            receipt = f.service.command(f.command(n)).receipt();
        }
        var node = (Map<?, ?>) receipt.get("after");
        String nodeId = node.get("id").toString();
        var body = ZoneSourceServiceTestAccess.map("contractVersion", "ZS-1", "operationId",
                UUID.randomUUID().toString(), "kind", "REGISTER_STREAM", "providerId", "" + t.provider(), "nodeId",
                nodeId, "externalId", "TEST-S-" + UUID.randomUUID(), "sensorType", "TEMPERATURE", "reason",
                "TEST-step2");
        var c = f.command(body);
        s.trace.begin();
        s.trace.failAfter = q -> q.startsWith("insert ") && q.contains("source_stream");
        try (var a = f.admin()) {
            assertThatThrownBy(() -> f.service.command(c)).isInstanceOf(ZoneSourceFailure.class);
        }
        s.trace.failAfter = null;
        try (var a = f.admin()) {
            assertThat(ZoneSourceCodecTestAccess.JSON
                    .valueToTree(f.service.operation(UUID.fromString((String) n.get("operationId")))).get("after"))
                    .isEqualTo(ZoneSourceCodecTestAccess.JSON.valueToTree(node));
            assertThatThrownBy(() -> f.service.operation(c.operationId())).isInstanceOf(ZoneSourceFailure.class);
            assertThat(f.service.command(c).replayed()).isFalse();
            assertThat(f.service.command(c).replayed()).isTrue();
            var duplicate = new LinkedHashMap<>(body);
            duplicate.put("operationId", UUID.randomUUID().toString());
            assertThatThrownBy(() -> f.service.command(f.command(duplicate))).isInstanceOf(ZoneSourceFailure.class)
                    .extracting("code").isEqualTo("ZS_IDENTITY_CONFLICT");
        }
    }
    @ParameterizedTest
    @ValueSource(strings = {"enabled", "station", "stream", "zone", "type", "version", "already-bound"})
    void exactInitialMappingNegativePermutationsHaveZeroEffects(String variant) {
        var t = f.target();
        var i = s.unboundIot(t);
        long v = f.root.queryForObject("SELECT version FROM " + f.app + ".iotlab_stream_mapping WHERE id=?", Long.class,
                i.mapping());
        if (variant.equals("enabled")) {
            f.root.update("UPDATE " + f.app + ".iotlab_stream_mapping SET enabled=true WHERE id=?", i.mapping());
        }
        if (variant.equals("station")) {
            f.root.update("UPDATE " + f.app + ".iotlab_stream_mapping SET station_id=102 WHERE id=?", i.mapping());
        }
        if (variant.equals("stream")) {
            f.root.update("UPDATE " + f.app + ".iotlab_stream_mapping SET stream_id=stream_id+9000000 WHERE id=?",
                    i.mapping());
        }
        if (variant.equals("zone")) {
            f.root.update("UPDATE " + f.app + ".iotlab_stream_mapping SET zone_id=? WHERE id=?", f.target().zone(),
                    i.mapping());
        }
        if (variant.equals("type")) {
            f.root.update("UPDATE " + f.app + ".iotlab_stream_mapping SET sensor_type='HUMIDITY' WHERE id=?",
                    i.mapping());
        }
        if (variant.equals("already-bound")) {
            var other = s.iot(t, false);
            i = new ZoneSourceProtocolSupport.Iot(i.stream(), other.mapping(), 0);
        }
        long observed = f.root.queryForObject("SELECT version FROM " + f.app + ".iotlab_stream_mapping WHERE id=?",
                Long.class, i.mapping());
        var b = f.assign(t, i.stream());
        b.putAll(ZoneSourceServiceTestAccess.map("mqttTopic", null, "mappingId", "" + i.mapping(),
                "expectedMappingVersion", "" + (variant.equals("version") ? observed + 1 : observed), "bindIfUnbound",
                true));
        String before = s.state();
        try (var a = f.admin()) {
            assertThatThrownBy(() -> f.service.command(f.command(b))).isInstanceOf(ZoneSourceFailure.class);
        }
        assertThat(s.state()).isEqualTo(before);
    }
    @Test
    void independentSensorsDoNotUseGlobalMutexAndSameTopicMetricsCanCoexist() throws Exception {
        var t = f.target();
        long hId = addSensor(t, SensorType.HUMIDITY);
        long hStream = new TransactionTemplate(f.manager).execute(tx -> {
            var a = new SourceStream();
            a.setProviderId(t.provider());
            a.setExternalNamespace("TOPIC:durian/" + t.code() + "/sensors");
            a.setExternalId("TEST-hum-" + UUID.randomUUID());
            a.setSensorType(SensorType.HUMIDITY);
            a.setCreatedAt(f.clock.instant());
            f.em.persist(a);
            f.em.flush();
            return a.getId();
        });
        var ht = new ZoneSourceIntegrationTest.Target(t.farm(), t.zone(), hId, t.code(), t.provider(), hStream);
        var b = f.assign(ht, hStream);
        b.put("expectedUnit", "%");
        var pool = Executors.newSingleThreadExecutor();
        s.trace.begin();
        s.trace.holdAfter = q -> q.contains(".sensor ") && q.contains("for no key update")
                && Thread.currentThread().getName().equals("held-sensor");
        try {
            var held = pool.submit(() -> {
                Thread.currentThread().setName("held-sensor");
                try (var a = f.admin()) {
                    return f.service.command(f.command(f.assign(t, t.stream())));
                }
            });
            assertThat(s.trace.reached.await(5, TimeUnit.SECONDS)).isTrue();
            try (var a = f.admin()) {
                assertThat(f.service.command(f.command(b)).replayed()).isFalse();
            }
            assertThat(held.isDone()).isFalse();
            s.trace.release.countDown();
            held.get(5, TimeUnit.SECONDS);
            assertThat(f.assignment(t.stream())).isPositive();
            assertThat(f.assignment(hStream)).isPositive();
        } finally {
            s.trace.release.countDown();
            pool.shutdownNow();
        }
    }
    Map<String, Object> mapping(long id) throws Exception {
        var all = ZoneSourceCodecTestAccess.JSON.readTree(
                h.mvc.perform(get("/api/admin/iotlab/mappings").header("Authorization", "Bearer " + h.admin()))
                        .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray());
        for (var row : all) {
            if (row.get("id").asLong() == id) {
                return ZoneSourceCodecTestAccess.JSON.convertValue(row, Map.class);
            }
        }
        throw new AssertionError("missing mapping");
    }
    @Test
    void initialBindingUsesOnlyActualAdminReadTokensAndStaleVersionCannotApply() throws Exception {
        var t = f.target();
        var i = s.unboundIot(t);
        var before = mapping(i.mapping());
        assertThat(before).containsEntry("providerId", null).containsEntry("sourceStreamId", null)
                .containsEntry("enabled", false);
        assertThat(before.get("version")).isInstanceOf(Number.class);
        var body = f.assign(t, i.stream());
        body.putAll(ZoneSourceServiceTestAccess.map("mqttTopic", null, "mappingId", before.get("id").toString(),
                "expectedMappingVersion", before.get("version").toString(), "bindIfUnbound", true,
                "expectedExternalSensorId", before.get("expectedSensorId"), "expectedUnit",
                before.get("expectedUnit")));
        var update = f.command(body);
        h.post(body, h.admin(), 201);
        var after = mapping(i.mapping());
        assertThat(((Number) after.get("sourceStreamId")).longValue()).isEqualTo(i.stream());
        assertThat(after.get("providerId")).isNotNull();
        assertThat(((Number) after.get("version")).longValue())
                .isGreaterThanOrEqualTo(((Number) before.get("version")).longValue());
        assertThat(after.get("enabled")).isEqualTo(false);
        var old = new LinkedHashMap<>(body);
        old.put("operationId", UUID.randomUUID().toString());
        old.putAll(ZoneSourceServiceTestAccess.map("newExpectedVersion", "1", "expectedCurrentState", "OPEN",
                "expectedCurrentAssignmentId", "" + f.assignment(i.stream()), "bindIfUnbound", false,
                "expectedMappingVersion", "" + (((Number) after.get("version")).longValue() + 1)));
        String state = s.state();
        h.post(old, h.admin(), 409);
        assertThat(s.state()).isEqualTo(state);
        for (var who : List.of(s.account(Role.OWNER, t.farm()), s.account(Role.EXPERT, null))) {
            h.mvc.perform(get("/api/admin/iotlab/mappings").header("Authorization", "Bearer " + h.token(who)))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(client, poller);
    }
    @Test
    void allMetadataInventoryAndDiagnosticsMakeZeroAcquisitionCalls() throws Exception {
        var t = f.target();
        var node = s.node(t);
        h.post(node, h.admin(), 201);
        try (var a = f.admin()) {
            f.service.command(f.command(f.assign(t, t.stream())));
        }
        for (String path : List.of("/api/v2/admin/source-providers", "/api/v2/admin/source-streams",
                "/api/v2/admin/source-streams/" + t.stream(), "/api/v2/admin/source-routing-contract",
                "/api/v2/admin/source-nodes?providerId=" + t.provider(), h.statusPath(t), h.history(t, t.sensor()),
                "/api/admin/iotlab/mappings")) {
            h.mvc.perform(get(path).header("Authorization", "Bearer " + h.admin())).andExpect(status().isOk());
        }
        verifyNoInteractions(client, poller);
    }
    @ParameterizedTest
    @ValueSource(strings = {"provider", "node", "stream"})
    void retirementAndRecordingRemainIndependentWithHistoricalEvidence(String kind) throws Exception {
        var t = f.target();
        var i = s.iot(t, true);
        var m = new TransactionTemplate(f.manager).execute(tx -> {
            var a = f.em.find(IotLabStreamMapping.class, i.mapping());
            a.getZone().getCode();
            return a;
        });
        var bridge = new IotLabAcquisitionBridge(new SourceIdentityProperties(true, false),
                repos.getRepository(SourceAssignmentRepository.class),
                repos.getRepository(SourceStreamRepository.class), repos.getRepository(SourceNodeRepository.class),
                repos.getRepository(SourceProviderRepository.class), writer(), f.clock);
        bridge.write(m, sensor(t.sensor()), "TEST-evidence-" + UUID.randomUUID(), 27,
                f.clock.instant().minusSeconds(86400), "C");
        long obj = kind.equals("stream")
                ? i.stream()
                : f.root.queryForObject("SELECT " + (kind.equals("provider") ? "provider_id" : "node_id") + " FROM "
                        + f.app + ".source_stream WHERE id=?", Long.class, i.stream());
        f.root.update("UPDATE " + f.app + ".source_" + kind + " SET retired_at=clock_timestamp() WHERE id=?", obj);
        String owner = h.token(s.account(Role.OWNER, t.farm()));
        String text = h.mvc.perform(get(h.statusPath(t)).header("Authorization", "Bearer " + owner))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(text).contains("RETIRED", "RECORDED_RECENTLY", "INGEST_ROW_PROCESSING").doesNotContain("ONLINE",
                "configRef", "createdBy", "expectedExternalSensorId");
        try (var a = f.admin()) {
            f.service.command(f.command(s.disable(t, i.stream(), i.assignment(), 1)));
        }
        var row = items(history(t, 100, "0")).get(0);
        assertThat(row).containsEntry("assignmentState", "CLOSED").containsEntry("registryState", "RETIRED");
        assertThat(row.get("recordingEvidence").toString()).contains("RECORDED_RECENTLY", "INGEST_ROW_PROCESSING");
    }
    @Test
    void sameTargetUnseenOldObservationKeepsTimestampAndOriginalRowsSurviveAllCommands() throws Exception {
        var t = f.target();
        var i = s.iot(t, true);
        var m = new TransactionTemplate(f.manager).execute(tx -> {
            var a = f.em.find(IotLabStreamMapping.class, i.mapping());
            a.getZone().getCode();
            return a;
        });
        var bridge = new IotLabAcquisitionBridge(new SourceIdentityProperties(true, false),
                repos.getRepository(SourceAssignmentRepository.class),
                repos.getRepository(SourceStreamRepository.class), repos.getRepository(SourceNodeRepository.class),
                repos.getRepository(SourceProviderRepository.class), writer(), f.clock);
        String event = "TEST-old-event-" + UUID.randomUUID();
        var old = f.clock.instant().minusSeconds(86400);
        var result = bridge.write(m, sensor(t.sensor()), event, 27, old, "C");
        String saved = f.root.queryForObject("SELECT to_jsonb(r)::text FROM " + f.app + ".sensor_reading r WHERE id=?",
                String.class, result.readingId());
        var row = f.root.queryForMap("SELECT record_at,received_at,source_assignment_id,time_basis FROM " + f.app
                + ".sensor_reading WHERE id=?", result.readingId());
        assertThat(((Timestamp) row.get("record_at")).toInstant()).isCloseTo(old,
                org.assertj.core.api.Assertions.within(1, ChronoUnit.MILLIS));
        assertThat(row).containsEntry("source_assignment_id", i.assignment()).containsEntry("time_basis",
                "PROVIDER_RESULT_TIME");
        assertThat(((Timestamp) row.get("received_at")).toInstant()).isAfter(old);
        try (var a = f.admin()) {
            f.service.command(f.command(f.assign(t, t.stream())));
            long next = f.second(t, true);
            f.service.command(f.command(s.replace(t, t.stream(), f.assignment(t.stream()), next)));
            f.service.command(f.command(s.disable(t, next, f.assignment(next), 1)));
            f.service.command(f.command(s.disable(t, i.stream(), i.assignment(), 1)));
        }
        assertThat(f.root.queryForObject("SELECT to_jsonb(r)::text FROM " + f.app + ".sensor_reading r WHERE id=?",
                String.class, result.readingId())).isEqualTo(saved);
    }
}
