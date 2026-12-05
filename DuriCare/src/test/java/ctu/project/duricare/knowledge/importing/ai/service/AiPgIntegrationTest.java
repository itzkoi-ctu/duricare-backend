package ctu.project.duricare.knowledge.importing.ai.service;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.knowledge.governance.service.ImportGovernanceAccess;
import ctu.project.duricare.knowledge.importing.ai.client.AiProvider;
import ctu.project.duricare.knowledge.importing.ai.client.AiProviderTestAccess;
import ctu.project.duricare.knowledge.importing.ai.config.AiProperties;
import ctu.project.duricare.knowledge.importing.ai.config.AiReadiness;
import ctu.project.duricare.knowledge.importing.ai.controller.AiAdvice;
import ctu.project.duricare.knowledge.importing.ai.controller.AiController;
import ctu.project.duricare.knowledge.importing.ai.dto.AiBlocks;
import ctu.project.duricare.knowledge.importing.ai.dto.AiJobState;
import ctu.project.duricare.knowledge.importing.ai.dto.AiOutput;
import ctu.project.duricare.knowledge.importing.ai.dto.AiProtocol;
import ctu.project.duricare.knowledge.importing.ai.exception.AiFailure;
import ctu.project.duricare.knowledge.importing.ai.repository.AiCatalog;
import ctu.project.duricare.knowledge.importing.ai.repository.AiStore;
import ctu.project.duricare.knowledge.importing.ai.worker.AiWorker;
import ctu.project.duricare.knowledge.importing.service.ImportJson;
import ctu.project.duricare.testing.TestDatabaseGuard;

import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.FileInfo;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.MetadataSuggestion;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.PreviewSession;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.calls;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.matches;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(TestDatabaseGuard.class)
class AiPgIntegrationTest {
    DriverManagerDataSource data;
    JdbcTemplate jdbc;
    TransactionTemplate tx;
    String app, ai;
    AiStore store;
    AiReadiness ready;
    AiSuggestionService service;
    AiProperties props;
    ImportGovernanceAccess access;
    UUID preview;
    Path evidence;
    @BeforeEach
    void fixture() throws Exception {
        String url = System.getenv("IOTLAB_TEST_DB_URL");
        assertTrue(url.matches("jdbc:postgresql://(?:127\\.0\\.0\\.1|localhost):[0-9]+/duricare_kia_fixture"),
                "Only the owned loopback AI database is accepted");
        data = new DriverManagerDataSource(url, System.getenv("IOTLAB_TEST_DB_USERNAME"),
                System.getenv("IOTLAB_TEST_DB_PASSWORD"));
        jdbc = new JdbcTemplate(data);
        tx = new TransactionTemplate(new DataSourceTransactionManager(data));
        String suffix = UUID.randomUUID().toString().replace("-", "");
        app = "test_kia_app_" + suffix;
        ai = "test_kia_ai_" + suffix;
        jdbc.execute("CREATE SCHEMA " + app);
        jdbc.execute("CREATE TABLE " + app
                + ".app_user(id bigint PRIMARY KEY,email text,role text,enabled boolean,farm_id bigint)");
        jdbc.execute("CREATE TABLE " + app + ".expert_profile(user_id bigint PRIMARY KEY,verification_status text)");
        jdbc.execute("INSERT INTO " + app
                + ".app_user VALUES(1,'test1@example.invalid','ADMIN',true,NULL),(2,'test2@example.invalid','ADMIN',true,NULL),(3,'test3@example.invalid','EXPERT',true,NULL),(4,'owner@example.invalid','OWNER',true,4)");
        jdbc.execute("INSERT INTO " + app + ".expert_profile VALUES(3,'VERIFIED')");
        jdbc.execute("CREATE TABLE " + app
                + ".knowledge_import_session(id uuid PRIMARY KEY,owner_user_id bigint,state text,version bigint,created_at timestamptz,expires_at timestamptz,purge_after timestamptz,file_info jsonb,preview jsonb,request_id uuid,request_sha256 text,receipt jsonb)");
        jdbc.execute(AiCatalog.resource("knowledge-import-ai-expand.sql").replace("__AI_SCHEMA__", ai)
                .replace("__APP_SCHEMA__", app).replace("__OWNER__", System.getenv("IOTLAB_TEST_DB_USERNAME")));
        store = new AiStore(jdbc, ai, app);
        props = new AiProperties();
        props.setEnabled(true);
        props.setDatabaseRoleProfile("PRIVILEGED_COMPAT_V1");
        var profile = ImportJson.JSON.createObjectNode();
        profile.put("schemaVersion", "KIA-ROLE-EVIDENCE-1");
        profile.put("profile", "PRIVILEGED_COMPAT_V1");
        profile.put("approvalReference", "TEST_ONLY_DISPOSABLE");
        profile.put("database", "duricare_kia_fixture");
        profile.put("schema", ai);
        profile.put("sessionUser", System.getenv("IOTLAB_TEST_DB_USERNAME"));
        profile.put("currentUser", System.getenv("IOTLAB_TEST_DB_USERNAME"));
        profile.set("roleAttributes",
                ImportJson.JSON.readTree(jdbc.queryForObject(AiRoleProfile.roleSql(), String.class)));
        profile.set("memberships",
                ImportJson.JSON.readTree(jdbc.queryForObject(AiRoleProfile.membershipsSql(), String.class)));
        profile.set("objectOwners",
                ImportJson.JSON.readTree(jdbc.queryForObject(AiRoleProfile.ownersSql(ai), String.class)));
        profile.put("dataApiExcluded", true);
        evidence = Files.createTempFile("kia-test-role-", ".json");
        byte[] bytes = AiCanonical.bytes(profile);
        Files.write(evidence, bytes);
        props.setDatabaseRoleEvidenceFile(evidence.toString());
        props.setDatabaseRoleEvidenceSha256(AiCanonical.sha(bytes));
        ready = new AiReadiness(props, store);
        ready.initialize();
        access = mock(ImportGovernanceAccess.class);
        actor(1, Role.ADMIN);
        service = new AiSuggestionService(access, store, ready, tx);
        preview = preview(1);
    }
    void actor(long id, Role role) {
        when(access.actor(true))
                .thenReturn(new ImportGovernanceAccess.Actor(id, "test" + id + "@example.invalid", role));
    }
    UUID preview(long owner) {
        UUID id = UUID.randomUUID();
        Instant now = Instant.now();
        var e = AiBlocksOutputTest.extraction("Chỉ tưới nếu đất khô.\nKhông tưới khi ngập.\n", "LINES");
        var file = new FileInfo("TEST.txt", "text/plain", 80L, "0".repeat(64));
        var p = new PreviewSession(id, 0L, "READY", now, now.plusSeconds(1800), now.plusSeconds(1800 + 2592000), file,
                e, new MetadataSuggestion(null, null, "UNKNOWN"), List.of(), "MANUAL_REQUIRED", null);
        jdbc.update("INSERT INTO " + app
                + ".knowledge_import_session VALUES(?,?,'READY',0,clock_timestamp(),clock_timestamp()+interval '30 minutes',clock_timestamp()+interval '31 days',?::jsonb,?::jsonb,NULL,NULL,NULL)",
                id, owner, ImportJson.encode(file), ImportJson.encode(p));
        return id;
    }
    AiProtocol.Create request(UUID id, UUID key) {
        var m = service.sourceMap(id);
        var s = AiBlocks.select(m,
                new AiBlocks.Selection(m.blocks().get(0).id(), m.blocks().get(m.blocks().size() - 1).id()));
        return new AiProtocol.Create("KIA-1", key, 0, m.extractionIdentityHash(), m.blockMapHash(), s.range(),
                s.selectionHash(), "KIA-PROMPT-1", "KIA-OUTPUT-1", "KIA-BUDGET-1", "KIA-CONSENT-1", true);
    }
    AiProtocol.Create request() {
        return request(preview, UUID.randomUUID());
    }
    AiJobState.Dispatch claim(UUID key) {
        return service.transaction(() -> store.claim(1, key));
    }
    long count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + ai + "." + table, Long.class);
    }
    @AfterEach
    void retainFixtureAndRemoveOnlyOwnedPrivateEvidence() throws Exception {
        if (evidence != null) {
            Files.deleteIfExists(evidence);
        }
    }
    @Test
    void currentRoleProfileAndExactExpansionPreserveOldSchemaAndRejectRepeat() {
        AiCatalog.require(jdbc, ai);
        assertEquals(7, jdbc.queryForObject("SELECT count(*) FROM pg_tables WHERE schemaname=?", Integer.class, ai));
        assertEquals(4, jdbc.queryForObject("SELECT count(*) FROM " + app + ".app_user", Integer.class));
        assertThrows(RuntimeException.class,
                () -> jdbc.execute(AiCatalog.resource("knowledge-import-ai-expand.sql").replace("__AI_SCHEMA__", ai)
                        .replace("__APP_SCHEMA__", app)
                        .replace("__OWNER__", System.getenv("IOTLAB_TEST_DB_USERNAME"))));
        AiCatalog.require(jdbc, ai);
    }
    @Test
    void sameEventReplayOneJobNoExtraBudgetAndRefreshDoesNotChangeIdentity() {
        var q = request();
        assertFalse(service.create(preview, () -> q).replayed());
        actor(1, Role.ADMIN);
        assertTrue(service.create(preview, () -> q).replayed());
        assertEquals(1, count("job"));
        assertEquals(1, count("operation_key"));
        assertEquals(1,
                jdbc.queryForObject("SELECT jobs FROM " + ai + ".budget WHERE scope='FEATURE_DAY'", Integer.class));
    }
    @Test
    void twoConnectionsSameActorSameKeyOnlyOneAdmission() throws Exception {
        var q = request();
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Boolean> run = () -> {
                start.await();
                return service.create(preview, () -> q).replayed();
            };
            var a = pool.submit(run);
            var b = pool.submit(run);
            start.countDown();
            assertNotEquals(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
        assertEquals(1, count("job"));
        assertEquals(1, count("operation_key"));
    }
    @Test
    void activeActorAcrossPreviewsDeniedWithoutBudgetCharge() {
        var q = request();
        service.create(preview, () -> q);
        var second = preview(1);
        var next = request(second, UUID.randomUUID());
        assertEquals(429, assertThrows(AiFailure.class, () -> service.create(second, () -> next)).status());
        assertEquals(1, count("job"));
        assertEquals(1, jdbc.queryForObject(
                "SELECT sum(jobs)::integer FROM " + ai + ".budget WHERE scope='FEATURE_DAY'", Integer.class));
    }
    @Test
    void primaryTransactionRollbackLeavesNoReceiptJobOrBudgetAndSamePid() {
        var q = request();
        assertThrows(IllegalStateException.class, () -> tx.execute(status -> {
            int pid = jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class);
            var s = store.preview(1, preview, true);
            var m = AiBlocks.build(s.preview().extraction(), s.expires());
            var selected = AiBlocks.select(m, q.selection());
            store.actor(1, "ADMIN");
            store.admit(1, "ADMIN", s, q, selected, AiPolicy.envelope(s.preview().extraction(), selected));
            assertEquals(pid, jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
            throw new IllegalStateException("TEST rollback");
        }));
        assertEquals(0, count("job"));
        assertEquals(0, count("operation_key"));
        assertEquals(0, count("budget"));
    }
    @Test
    void crossActorOwnershipPrecedesDisabledFeatureAndMalformedPayload() {
        props.setEnabled(false);
        actor(2, Role.ADMIN);
        AtomicBooleanRead body = new AtomicBooleanRead();
        assertEquals(404, assertThrows(AiFailure.class, () -> service.create(preview, () -> {
            body.called = true;
            throw new AssertionError();
        })).status());
        assertFalse(body.called);
        actor(1, Role.ADMIN);
        assertEquals("ai_disabled", assertThrows(AiFailure.class, () -> service.sourceMap(preview)).code());
    }
    static class AtomicBooleanRead {
        boolean called;
    }
    @Test
    void slotAcrossActorsAndNamespacesAndUnknownOutcomeNeverResends() {
        var q = request();
        service.create(preview, () -> q);
        var a = claim(q.operationId());
        assertNotNull(a);
        actor(2, Role.ADMIN);
        var p2 = preview(2);
        var q2 = request(p2, q.operationId());
        service.create(p2, () -> q2);
        assertNull(service.transaction(() -> store.claim(2, q2.operationId())));
        service.transaction(() -> {
            store.finish(a, new AiProvider.Reply("UNKNOWN", null, null, null, null, null, 0), null);
            return null;
        });
        assertEquals("OUTCOME_UNKNOWN", store.job(1, q.operationId(), false).state());
        assertTrue(jdbc.queryForObject("SELECT quarantined FROM " + ai + ".provider_slot", Boolean.class));
        assertNull(service.transaction(() -> store.claim(2, q2.operationId())));
        assertEquals(1, count("attempt"));
        actor(3, Role.EXPERT);
        var p3 = preview(3);
        var q3 = request(p3, UUID.randomUUID());
        assertEquals("ai_recovery_required", assertThrows(AiFailure.class, () -> service.create(p3, () -> q3)).code());
        assertEquals(2, count("job"));
    }
    @Test
    void successfulResultVerbatimRefreshReadableThenExpiredContentDeniedAndScrubbed() {
        var q = request();
        service.create(preview, () -> q);
        var d = claim(q.operationId());
        var s = store.preview(1, preview, false);
        var selected = AiBlocks.select(AiBlocks.build(s.preview().extraction(), s.expires()), q.selection());
        String answer = new String(AiBlocksOutputTest.output(selected, ""), StandardCharsets.UTF_8);
        var reply = new AiProvider.Reply("OK", answer, "stop", "TEST model", 12, 5, 0);
        var result = service.transaction(() -> store.reconstruct(d, reply));
        service.transaction(() -> {
            store.finish(d, reply, result);
            return null;
        });
        assertEquals("SUCCEEDED", service.get(preview, q.operationId()).get("state"));
        assertEquals(true, service.get(preview, q.operationId()).get("applyEligible"));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM " + ai + ".provider_slot WHERE actor_id IS NOT NULL",
                Integer.class));
        actor(1, Role.ADMIN);
        assertEquals(true, service.get(preview, q.operationId()).get("applyEligible"));
        jdbc.update(
                "UPDATE " + app
                        + ".knowledge_import_session SET expires_at=clock_timestamp()-interval '1 second' WHERE id=?",
                preview);
        assertEquals(false, service.get(preview, q.operationId()).get("contentAvailable"));
        service.transaction(() -> {
            store.sweepOne(1, q.operationId());
            return null;
        });
        assertNull(jdbc.queryForObject("SELECT selected_input::text FROM " + ai + ".content", String.class));
    }
    @Test
    void queuedCancelReplayDoesNotDeletePreviewAndRetainsNoText() {
        var q = request();
        service.create(preview, () -> q);
        long version = store.job(1, q.operationId(), false).version();
        var cancel = new AiProtocol.Cancel(UUID.randomUUID(), version);
        var r = service.cancel(preview, q.operationId(), () -> cancel);
        assertEquals("CANCELLED_BEFORE_DISPATCH", r.get("state"));
        assertEquals(r.get("state"), service.cancel(preview, q.operationId(), () -> cancel).get("state"));
        assertEquals(0, count("attempt"));
        assertEquals(1,
                jdbc.queryForObject("SELECT count(*) FROM " + app + ".knowledge_import_session", Integer.class));
        assertNull(store.result(store.job(1, q.operationId(), false)));
    }
    @Test
    void cancelAfterReservationKeepsPossibleDispatchAndLateResultFenced() {
        var q = request();
        service.create(preview, () -> q);
        var d = claim(q.operationId());
        var r = service.cancel(preview, q.operationId(),
                () -> new AiProtocol.Cancel(UUID.randomUUID(), d.job().version()));
        assertEquals("CANCEL_REQUESTED", r.get("state"));
        assertEquals(true, ((Map<?, ?>) r.get("cancellation")).get("possiblyDispatched"));
        service.transaction(() -> {
            store.finish(d, new AiProvider.Reply("FATAL", null, null, null, null, null, 0), null);
            return null;
        });
        assertEquals("CANCELLED_AFTER_DISPATCH", store.job(1, q.operationId(), false).state());
        assertEquals(false, service.get(preview, q.operationId()).get("applyEligible"));
    }
    @Test
    void nonSuperBypassRoleIsHonestWhileBrowserAclAndRlsDeny() throws Exception {
        assertFalse(jdbc.queryForObject("SELECT rolsuper FROM pg_roles WHERE rolname=current_user", Boolean.class));
        assertTrue(jdbc.queryForObject("SELECT rolbypassrls FROM pg_roles WHERE rolname=current_user", Boolean.class));
        var q = request();
        service.create(preview, () -> q);
        assertEquals(1, count("job"));
        actor(2, Role.ADMIN);
        assertEquals(404, assertThrows(AiFailure.class, () -> service.get(preview, q.operationId())).status());
        var browser = new JdbcTemplate(new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"),
                "test_import_browser", "TEST_ONLY_IMPORT_BROWSER"));
        assertThrows(RuntimeException.class,
                () -> browser.queryForObject("SELECT count(*) FROM " + ai + ".job", Long.class));
        tx.execute(status -> {
            jdbc.execute("GRANT USAGE ON SCHEMA " + ai + " TO test_import_browser");
            jdbc.execute("GRANT SELECT ON " + ai + ".job TO test_import_browser");
            return null;
        });
        assertEquals(0, browser.queryForObject("SELECT count(*) FROM " + ai + ".job", Long.class));
        jdbc.execute("ALTER TABLE " + ai + ".job FORCE ROW LEVEL SECURITY");
        assertEquals(1, count("job"));
    }
    @Test
    void roleEvidenceUnverifiedHashNetworkPathAndCatalogDriftFailClosed() {
        var bad = new AiProperties();
        bad.setEnabled(true);
        assertThrows(AiFailure.class, () -> new AiRoleProfile(bad));
        bad.setDatabaseRoleProfile("PRIVILEGED_COMPAT_V1");
        bad.setDatabaseRoleEvidenceSha256("0".repeat(64));
        bad.setDatabaseRoleEvidenceFile("\\\\network\\private\\manifest.json");
        assertThrows(AiFailure.class, () -> new AiRoleProfile(bad));
        tx.execute(status -> {
            jdbc.execute("ALTER TABLE " + ai + ".content DISABLE ROW LEVEL SECURITY");
            assertThrows(AiFailure.class, () -> AiCatalog.require(jdbc, ai));
            status.setRollbackOnly();
            return null;
        });
        AiCatalog.require(jdbc, ai);
    }
    @Test
    void twoReplicaClaimsAllowOneGlobalFlightAndLateEpochCannotTouchNewFlight() throws Exception {
        var q = request();
        service.create(preview, () -> q);
        actor(2, Role.ADMIN);
        var p2 = preview(2);
        var q2 = request(p2, UUID.randomUUID());
        service.create(p2, () -> q2);
        var begin = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        AiJobState.Dispatch first;
        try {
            var a = pool.submit(() -> {
                begin.await();
                return service.transaction(() -> store.claim(1, q.operationId()));
            });
            var b = pool.submit(() -> {
                begin.await();
                return service.transaction(() -> store.claim(2, q2.operationId()));
            });
            begin.countDown();
            var da = a.get(10, TimeUnit.SECONDS);
            var db = b.get(10, TimeUnit.SECONDS);
            assertTrue((da == null) != (db == null));
            first = da == null ? db : da;
        } finally {
            pool.shutdownNow();
        }
        service.transaction(() -> {
            store.finish(first, new AiProvider.Reply("FATAL", null, null, null, null, null, 0), null);
            return null;
        });
        long nextActor = first.job().actor() == 1 ? 2 : 1;
        UUID nextId = nextActor == 1 ? q.operationId() : q2.operationId();
        var next = service.transaction(() -> store.claim(nextActor, nextId));
        assertNotNull(next);
        service.transaction(() -> {
            store.finish(first, new AiProvider.Reply("FATAL", null, null, null, null, null, 0), null);
            return null;
        });
        assertEquals(nextId, jdbc.queryForObject("SELECT operation_id FROM " + ai + ".provider_slot", UUID.class));
        assertEquals(next.epoch(), jdbc.queryForObject("SELECT epoch FROM " + ai + ".provider_slot", Long.class));
    }
    @Test
    void oneRepairOnlyAndNoResetRefundAfterFailure() throws Exception {
        var q = request();
        service.create(preview, () -> q);
        var d = claim(q.operationId());
        service.transaction(() -> {
            store.finish(d, new AiProvider.Reply("INVALID", null, null, "TEST", 8, 2, 0), null);
            return null;
        });
        assertEquals("RETRY_WAIT", store.job(1, q.operationId(), false).state());
        assertEquals(1,
                jdbc.queryForObject("SELECT jobs FROM " + ai + ".budget WHERE scope='FEATURE_DAY'", Integer.class));
        assertEquals("0.075000", jdbc.queryForObject(
                "SELECT reserved_usd::text FROM " + ai + ".budget WHERE scope='FEATURE_DAY'", String.class));
        Thread.sleep(5100);
        var repair = claim(q.operationId());
        assertNotNull(repair);
        assertTrue(repair.repair());
        service.transaction(() -> {
            store.finish(repair, new AiProvider.Reply("RETRY", null, null, null, null, null, 0), null);
            return null;
        });
        assertEquals("FAILED", store.job(1, q.operationId(), false).state());
        assertEquals(2, count("attempt"));
        assertTrue(service.create(preview, () -> q).replayed());
        assertEquals(1, count("job"));
    }
    @Test
    void offPresentSchemaStillScrubsAndFencesQueuedWithoutProvider() {
        var q = request();
        service.create(preview, () -> q);
        props.setEnabled(false);
        var calls = new AtomicInteger();
        try (var worker = new AiWorker(service, () -> {
            calls.incrementAndGet();
            throw new AssertionError("No provider while OFF");
        })) {
            worker.sweep();
            worker.tick();
        }
        assertEquals(0, calls.get());
        assertEquals("FAILED", store.job(1, q.operationId(), false).state());
        assertNull(jdbc.queryForObject("SELECT selected_input::text FROM " + ai + ".content", String.class));
    }
    @Test
    void originalPreviewConsumeAndRoleRevocationDenyOutputAndCleanupNeverPublishes() {
        var q = request();
        service.create(preview, () -> q);
        jdbc.update("UPDATE " + app + ".knowledge_import_session SET state='CONSUMED' WHERE id=?", preview);
        service.transaction(() -> {
            store.sweepOne(1, q.operationId());
            return null;
        });
        assertEquals("EXPIRED", store.job(1, q.operationId(), false).state());
        assertEquals(false, service.get(preview, q.operationId()).get("contentAvailable"));
        assertEquals(0, count("attempt"));
        assertEquals(3, jdbc.queryForObject("SELECT count(*) FROM pg_tables WHERE schemaname=?", Integer.class, app));
    }
    @Test
    void invalidOutputWorkerLogsSafeCategoryAndKeepsSingleRepairAndScrub() throws Exception {
        var q = request();
        service.create(preview, () -> q);
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var calls = new AtomicInteger();
        String rejected = "{\"schemaVersion\":\"KIA-OUTPUT-1\",\"outcome\":\"NO_SUGGESTIONS\",\"suggestions\":[],\"PRIVATE_PROVIDER_SENTINEL\":\"TEST_ONLY_DO_NOT_LOG\"}";
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
            byte[] body = AiProviderWireTest.completion(rejected).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        var logger = (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(AiWorker.class);
        var logs = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        logs.start();
        logger.addAppender(logs);
        server.start();
        try (var worker = new AiWorker(service, () -> AiProviderTestAccess.create("TEST_ONLY",
                "http://127.0.0.1:" + server.getAddress().getPort(), Duration.ofSeconds(5)))) {
            worker.tick();
            assertEquals("RETRY_WAIT", store.job(1, q.operationId(), false).state());
            assertEquals(1, calls.get());
            Thread.sleep(5100);
            worker.tick();
            var job = store.job(1, q.operationId(), false);
            assertEquals("FAILED", job.state());
            assertEquals("invalid_output", job.reason());
            assertTrue(job.summary().path("repairUsed").asBoolean());
            assertEquals(2, job.attempts());
            assertEquals(2, calls.get());
            assertEquals(2, count("attempt"));
            assertEquals(1, count("job"));
            assertEquals(1,
                    jdbc.queryForObject("SELECT jobs FROM " + ai + ".budget WHERE scope='FEATURE_DAY'", Integer.class));
            assertNull(jdbc.queryForObject("SELECT selected_input::text FROM " + ai + ".content", String.class));
            assertNull(jdbc.queryForObject("SELECT validated_result::text FROM " + ai + ".content", String.class));
            assertNull(jdbc.queryForObject("SELECT actor_id FROM " + ai + ".provider_slot WHERE id=1", Long.class));
            assertEquals(2, logs.list.size());
            for (int i = 0; i < 2; i++) {
                var event = logs.list.get(i);
                assertEquals("Knowledge import AI validation rejected operation=" + q.operationId() + " attempt="
                        + (i + 1) + " reason=ROOT_FIELDS", event.getFormattedMessage());
                assertNull(event.getThrowableProxy());
                assertFalse(event.getFormattedMessage().contains("PRIVATE_PROVIDER_SENTINEL"));
                assertFalse(event.getFormattedMessage().contains("TEST_ONLY_DO_NOT_LOG"));
            }
            worker.tick();
            assertEquals(2, calls.get());
        } finally {
            server.stop(0);
            logger.detachAppender(logs);
            logs.stop();
        }
    }
    @Test
    void overlapGetsOneRepairThenValidPartitionKeepsSameScopeAndSource() throws Exception {
        var extraction = AiBlocksOutputTest.extraction(("TEST " + "x".repeat(895) + "\n").repeat(3), "LINES");
        var previewJson = (ObjectNode) ImportJson.JSON.readTree(jdbc.queryForObject(
                "SELECT preview::text FROM " + app + ".knowledge_import_session WHERE id=?", String.class, preview));
        previewJson.set("extraction", ImportJson.JSON.valueToTree(extraction));
        jdbc.update("UPDATE " + app + ".knowledge_import_session SET preview=?::jsonb WHERE id=?",
                ImportJson.JSON.writeValueAsString(previewJson), preview);
        var q = request();
        service.create(preview, () -> q);
        var selected = AiBlocksOutputTest.all(extraction);
        String invalid = new String(
                AiRangeOrderTest.output(List.of(AiRangeOrderTest.range(selected, 0, 1, "TEST_PRIVATE_PREVIOUS_OUTPUT"),
                        AiRangeOrderTest.range(selected, 1, 2, "TEST overlap"))),
                StandardCharsets.UTF_8);
        String valid = new String(AiRangeOrderTest.output(List.of(AiRangeOrderTest.range(selected, 0, 1, "TEST first"),
                AiRangeOrderTest.range(selected, 2, 2, "TEST second"))), StandardCharsets.UTF_8);
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var bodies = Collections.synchronizedList(new ArrayList<String>());
        server.createContext("/", exchange -> {
            synchronized (bodies) {
                bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                byte[] body = AiProviderWireTest.completion(bodies.size() == 1 ? invalid : valid)
                        .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
            exchange.close();
        });
        server.start();
        try (var worker = new AiWorker(service, () -> AiProviderTestAccess.create("TEST_ONLY",
                "http://127.0.0.1:" + server.getAddress().getPort(), Duration.ofSeconds(5)))) {
            worker.tick();
            assertEquals("RETRY_WAIT", store.job(1, q.operationId(), false).state());
            Thread.sleep(5100);
            worker.tick();
            assertEquals("SUCCEEDED", store.job(1, q.operationId(), false).state());
            assertEquals(2, bodies.size());
            assertEquals(2, count("attempt"));
            var first = ImportJson.JSON.readTree(bodies.get(0));
            var second = ImportJson.JSON.readTree(bodies.get(1));
            assertEquals(first.get("messages").get(1), second.get("messages").get(1));
            assertTrue(second.get("messages").get(0).get("content").asString().contains("no shared block or endpoint"));
            assertFalse(bodies.get(1).contains("TEST_PRIVATE_PREVIOUS_OUTPUT"));
            var reconstructed = AiOutput.validate(valid.getBytes(StandardCharsets.UTF_8), "stop", extraction, selected);
            assertEquals(extraction.text().substring(0, selected.blocks().get(1).end()).strip(),
                    reconstructed.suggestions().get(0).content());
            assertEquals(extraction.text().substring(selected.blocks().get(2).start()).strip(),
                    reconstructed.suggestions().get(1).content());
            assertEquals(1,
                    jdbc.queryForObject("SELECT jobs FROM " + ai + ".budget WHERE scope='FEATURE_DAY'", Integer.class));
            assertNull(jdbc.queryForObject("SELECT actor_id FROM " + ai + ".provider_slot WHERE id=1", Long.class));
            worker.tick();
            assertEquals(2, bodies.size());
        } finally {
            server.stop(0);
        }
    }
    @Test
    void actualWorkerUsesLoopbackSdkAndFinishesNoSuggestionsWithoutDraft() throws Exception {
        var q = request();
        service.create(preview, () -> q);
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var calls = new AtomicInteger();
        var heldTransactions = new AtomicInteger(-1);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            heldTransactions.set(jdbc.queryForObject(
                    "SELECT count(*)::integer FROM pg_stat_activity WHERE datname=current_database() AND usename=current_user AND state='idle in transaction'",
                    Integer.class));
            exchange.getRequestBody().readAllBytes();
            byte[] body = AiProviderWireTest
                    .completion(
                            "{\"schemaVersion\":\"KIA-OUTPUT-1\",\"outcome\":\"NO_SUGGESTIONS\",\"suggestions\":[]}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try (var worker = new AiWorker(service, () -> AiProviderTestAccess.create("TEST_ONLY",
                "http://127.0.0.1:" + server.getAddress().getPort(), Duration.ofSeconds(5)))) {
            worker.tick();
        } finally {
            server.stop(0);
        }
        assertEquals(1, calls.get());
        assertEquals(0, heldTransactions.get());
        assertEquals("NO_SUGGESTIONS", store.job(1, q.operationId(), false).state());
        assertEquals(false, service.get(preview, q.operationId()).get("applyEligible"));
        assertEquals(1, count("attempt"));
    }
    @Test
    void malformedAndStaleInputCreatesNoJobReceiptOrBudget() {
        var good = request();
        var bad = new AiProtocol.Create(good.contractVersion(), good.operationId(), good.importVersion(),
                good.extractionIdentityHash(), good.blockMapHash(), good.selection(), "0".repeat(64),
                good.promptVersion(), good.outputSchemaVersion(), good.budgetPolicyVersion(),
                good.scopeConsentVersion(), true);
        assertEquals("stale_selection", assertThrows(AiFailure.class, () -> service.create(preview, () -> bad)).code());
        assertEquals(0, count("job"));
        assertEquals(0, count("operation_key"));
        assertEquals(0, count("budget"));
    }
    @Test
    void membershipAndDefaultGrantDriftCannotHideBehindTableAcl() {
        var profile = new AiRoleProfile(props);
        tx.execute(status -> {
            jdbc.execute("ALTER DEFAULT PRIVILEGES IN SCHEMA " + ai + " GRANT SELECT ON TABLES TO test_import_browser");
            assertThrows(AiFailure.class, () -> profile.startup(jdbc, ai));
            status.setRollbackOnly();
            return null;
        });
        profile.startup(jdbc, ai);
    }
    @Test
    void missingOrAlteredEvidenceHashAndCatalogFunctionBodyRefused() throws Exception {
        props.setDatabaseRoleEvidenceSha256("0".repeat(64));
        assertThrows(AiFailure.class, () -> new AiRoleProfile(props));
        tx.execute(status -> {
            jdbc.execute("ALTER FUNCTION " + ai + ".kia_key_guard() SECURITY DEFINER");
            assertThrows(AiFailure.class, () -> AiCatalog.require(jdbc, ai));
            status.setRollbackOnly();
            return null;
        });
        AiCatalog.require(jdbc, ai);
    }
    @Test
    void summaryCompactionLeavesPermanentPrivateKeyAndNeverReusesIt() {
        var q = request();
        service.create(preview, () -> q);
        service.cancel(preview, q.operationId(), () -> new AiProtocol.Cancel(UUID.randomUUID(), 0));
        jdbc.update("UPDATE " + ai
                + ".job SET version=version+1,updated_at=clock_timestamp()-interval '31 days' WHERE actor_id=1 AND operation_id=?",
                q.operationId());
        service.transaction(() -> {
            store.sweepOne(1, q.operationId());
            return null;
        });
        assertEquals(0, count("job"));
        assertEquals(0, count("content"));
        assertTrue(store.key(1, q.operationId(), false).receipt().get("compacted").asBoolean());
        UUID newPreview = preview(1);
        var reused = request(newPreview, q.operationId());
        assertEquals("idempotency_conflict",
                assertThrows(AiFailure.class, () -> service.create(newPreview, () -> reused)).code());
        actor(2, Role.ADMIN);
        assertEquals(404, assertThrows(AiFailure.class, () -> service.get(preview, q.operationId())).status());
    }
    @Test
    void revokedExpertIsDeniedAtReadDispatchAndSweptWithoutNewCall() {
        actor(3, Role.EXPERT);
        UUID p = preview(3);
        var q = request(p, UUID.randomUUID());
        service.create(p, () -> q);
        jdbc.update("UPDATE " + app + ".expert_profile SET verification_status='UNVERIFIED' WHERE user_id=3");
        assertThrows(ForbiddenException.class, () -> service.get(p, q.operationId()));
        assertTrue(service.transaction(() -> store.sweepCandidates()).stream()
                .anyMatch(v -> q.operationId().equals(v.get("operation_id"))));
        service.transaction(() -> {
            store.sweepOne(3, q.operationId());
            return null;
        });
        assertNull(service.transaction(() -> store.claim(3, q.operationId())));
        assertEquals(0, count("attempt"));
        assertNull(jdbc.queryForObject("SELECT selected_input::text FROM " + ai + ".content", String.class));
    }
    @Test
    void deterministicExpansionRollbackLeavesNoPartialSchema() {
        String other = ai + "_x";
        String migration = AiCatalog.resource("knowledge-import-ai-expand.sql").replace("__AI_SCHEMA__", other)
                .replace("__APP_SCHEMA__", app).replace("__OWNER__", System.getenv("IOTLAB_TEST_DB_USERNAME"))
                .replace("CREATE FUNCTION " + other + ".kia_key_guard()",
                        "SELECT no_such_kia_fixture_function();\nCREATE FUNCTION " + other + ".kia_key_guard()");
        assertThrows(RuntimeException.class, () -> jdbc.execute(migration));
        assertNull(jdbc.queryForObject("SELECT to_regnamespace(?)::text", String.class, other));
        AiCatalog.require(jdbc, ai);
    }
    @Test
    void requestBodyReadHoldsNoJdbcTransactionAndAuthorityRecheckedAfterRead() {
        var q = request();
        service.create(preview, () -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
            return q;
        });
        service.cancel(preview, q.operationId(), () -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
            return new AiProtocol.Cancel(UUID.randomUUID(), 0);
        });
        var next = request(preview, UUID.randomUUID());
        assertThrows(ForbiddenException.class, () -> service.create(preview, () -> {
            jdbc.update("UPDATE " + app + ".app_user SET enabled=false WHERE id=1");
            return next;
        }));
        assertEquals(1, count("job"));
    }
    @Test
    @Timeout(80)
    void orphanedReservationIsQuarantinedAfterWallBoundNeverReclaimedForResend() throws Exception {
        var q = request();
        service.create(preview, () -> q);
        var dispatched = claim(q.operationId());
        assertNotNull(dispatched);
        Thread.sleep(66000);
        service.transaction(() -> {
            store.sweepOne(1, q.operationId());
            return null;
        });
        assertEquals("OUTCOME_UNKNOWN", store.job(1, q.operationId(), false).state());
        assertTrue(jdbc.queryForObject("SELECT quarantined FROM " + ai + ".provider_slot", Boolean.class));
        assertNull(claim(q.operationId()));
        assertEquals(1, count("attempt"));
        jdbc.update(
                "UPDATE " + app
                        + ".knowledge_import_session SET expires_at=clock_timestamp()-interval '1 second' WHERE id=?",
                preview);
        service.transaction(() -> {
            store.sweepOne(1, q.operationId());
            return null;
        });
        assertEquals("OUTCOME_UNKNOWN", store.job(1, q.operationId(), false).state());
        assertTrue(jdbc.queryForObject("SELECT quarantined FROM " + ai + ".provider_slot", Boolean.class));
        service.transaction(() -> {
            store.finish(dispatched, new AiProvider.Reply("UNKNOWN", null, null, null, null, null, 0), null);
            return null;
        });
        assertEquals("OUTCOME_UNKNOWN", store.job(1, q.operationId(), false).state());
        service.transaction(() -> {
            store.finish(dispatched, new AiProvider.Reply("FATAL", null, null, null, null, null, 0), null);
            return null;
        });
        assertSettledStale(q.operationId());
        assertEquals(1, count("attempt"));
        assertTrue(ready.healthy());
    }
    void assertSettledStale(UUID id) {
        assertEquals("STALE", store.job(1, id, false).state());
        assertNull(jdbc.queryForObject("SELECT actor_id FROM " + ai + ".provider_slot", Long.class));
        assertFalse(jdbc.queryForObject("SELECT quarantined FROM " + ai + ".provider_slot", Boolean.class));
        assertNull(
                jdbc.queryForObject("SELECT active_operation FROM " + ai + ".actor_gate WHERE actor_id=1", UUID.class));
        assertNull(jdbc.queryForObject(
                "SELECT selected_input::text FROM " + ai + ".content WHERE actor_id=1 AND operation_id=?", String.class,
                id));
        assertNull(jdbc.queryForObject(
                "SELECT validated_result::text FROM " + ai + ".content WHERE actor_id=1 AND operation_id=?",
                String.class, id));
    }
    @ParameterizedTest
    @ValueSource(strings = {"EXPIRED", "CONSUMED", "ACTOR_DISABLED"})
    void definitiveLateUnknownCompletionCommitsThroughGuardWithoutRedispatch(String invalid) {
        var q = request();
        service.create(preview, () -> q);
        var d = claim(q.operationId());
        service.transaction(() -> {
            store.finish(d, new AiProvider.Reply("UNKNOWN", null, null, null, null, null, 0), null);
            return null;
        });
        if (invalid.equals("ACTOR_DISABLED")) {
            jdbc.update("UPDATE " + app + ".app_user SET enabled=false WHERE id=1");
        } else {
            jdbc.update("UPDATE " + app + ".knowledge_import_session SET state=? WHERE id=?", invalid, preview);
        }
        var wrong = new AiJobState.Dispatch(d.job(), d.epoch() + 1, d.ordinal(), d.envelope(), false);
        service.transaction(() -> {
            store.finish(wrong, new AiProvider.Reply("FATAL", null, null, null, null, null, 0), null);
            return null;
        });
        assertEquals("OUTCOME_UNKNOWN", store.job(1, q.operationId(), false).state());
        assertTrue(jdbc.queryForObject("SELECT quarantined FROM " + ai + ".provider_slot", Boolean.class));
        service.transaction(() -> {
            store.finish(d, new AiProvider.Reply("FATAL", null, null, null, null, null, 0), null);
            return null;
        });
        assertSettledStale(q.operationId());
        assertEquals(1, count("attempt"));
        assertNull(claim(q.operationId()));
        AiCatalog.require(jdbc, ai);
    }
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @Timeout(25)
    void transportCancellationUsesActorAndUuidWithRealSdk(boolean cancelOwner) throws Exception {
        var q = request();
        service.create(preview, () -> q);
        actor(2, Role.ADMIN);
        var otherPreview = preview(2);
        var other = request(otherPreview, q.operationId());
        service.create(otherPreview, () -> other);
        var entered = new CountDownLatch(1);
        var respond = new CountDownLatch(1);
        var calls = new AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
            entered.countDown();
            try {
                if (!respond.await(15, TimeUnit.SECONDS)) {
                    return;
                }
                byte[] body = AiProviderWireTest.completion(
                        "{\"schemaVersion\":\"KIA-OUTPUT-1\",\"outcome\":\"NO_SUGGESTIONS\",\"suggestions\":[]}")
                        .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        server.start();
        var pool = Executors.newSingleThreadExecutor();
        try (var worker = new AiWorker(service, () -> AiProviderTestAccess.create("TEST_ONLY",
                "http://127.0.0.1:" + server.getAddress().getPort(), Duration.ofSeconds(10)))) {
            var flight = pool.submit(worker::tick);
            assertTrue(entered.await(10, TimeUnit.SECONDS));
            long targetActor = cancelOwner ? 1 : 2;
            UUID targetPreview = cancelOwner ? preview : otherPreview;
            actor(targetActor, Role.ADMIN);
            long version = store.job(targetActor, q.operationId(), false).version();
            service.cancel(targetPreview, q.operationId(), () -> new AiProtocol.Cancel(UUID.randomUUID(), version));
            if (cancelOwner) {
                flight.get(5, TimeUnit.SECONDS);
                assertEquals("CANCEL_REQUESTED", store.job(1, q.operationId(), false).state());
                assertTrue(jdbc.queryForObject("SELECT quarantined FROM " + ai + ".provider_slot", Boolean.class));
                assertEquals("QUEUED", store.job(2, q.operationId(), false).state());
            } else {
                assertThrows(TimeoutException.class, () -> flight.get(300, TimeUnit.MILLISECONDS));
                assertEquals("RUNNING", store.job(1, q.operationId(), false).state());
                assertEquals("CANCELLED_BEFORE_DISPATCH", store.job(2, q.operationId(), false).state());
                assertFalse(jdbc.queryForObject("SELECT quarantined FROM " + ai + ".provider_slot", Boolean.class));
                respond.countDown();
                flight.get(5, TimeUnit.SECONDS);
                assertEquals("NO_SUGGESTIONS", store.job(1, q.operationId(), false).state());
                assertNull(jdbc.queryForObject("SELECT actor_id FROM " + ai + ".provider_slot", Long.class));
                assertFalse(jdbc.queryForObject("SELECT quarantined FROM " + ai + ".provider_slot", Boolean.class));
            }
            assertEquals(1, calls.get());
            assertEquals(1, count("attempt"));
            assertTrue(ready.healthy());
        } finally {
            respond.countDown();
            pool.shutdownNow();
            server.stop(0);
        }
    }
    @Test
    void exactReplayNearExpiryUsesOriginalPinsAndNoNewBudgetThroughController() throws Exception {
        var q = request();
        jdbc.update(
                "UPDATE " + app
                        + ".knowledge_import_session SET expires_at=clock_timestamp()+interval '66 seconds' WHERE id=?",
                preview);
        assertFalse(service.create(preview, () -> q).replayed());
        jdbc.update("UPDATE " + app
                + ".knowledge_import_session SET expires_at=clock_timestamp()+interval '64 seconds',version=version+1 WHERE id=?",
                preview);
        var before = store.job(1, q.operationId(), false);
        var budgets = jdbc.queryForList("SELECT * FROM " + ai + ".budget ORDER BY scope,scope_key");
        var mvc = MockMvcBuilders.standaloneSetup(new AiController(service)).setControllerAdvice(new AiAdvice())
                .build();
        String path = "/api/knowledge/imports/" + preview + "/ai-suggestions";
        mvc.perform(MockMvcRequestBuilders.post(path).contentType("application/json").content(AiCanonical.bytes(q)))
                .andExpect(MockMvcResultMatchers.status().isOk())
                .andExpect(MockMvcResultMatchers.jsonPath("$.operationId").value(q.operationId().toString()));
        assertTrue(service.transaction(() -> store.admit(1, "ADMIN", store.preview(1, preview, false), q, null, null)));
        assertEquals(before, store.job(1, q.operationId(), false));
        assertEquals(budgets, jdbc.queryForList("SELECT * FROM " + ai + ".budget ORDER BY scope,scope_key"));
        assertEquals(1, count("operation_key"));
        assertEquals(1, count("job"));
        assertEquals(0, count("attempt"));
        var changed = new AiProtocol.Create(q.contractVersion(), q.operationId(), q.importVersion() + 1,
                q.extractionIdentityHash(), q.blockMapHash(), q.selection(), q.selectionHash(), q.promptVersion(),
                q.outputSchemaVersion(), q.budgetPolicyVersion(), q.scopeConsentVersion(), true);
        assertEquals("idempotency_conflict",
                assertThrows(AiFailure.class, () -> service.create(preview, () -> changed)).code());
        var fresh = new AiProtocol.Create(q.contractVersion(), UUID.randomUUID(), 1, q.extractionIdentityHash(),
                q.blockMapHash(), q.selection(), q.selectionHash(), q.promptVersion(), q.outputSchemaVersion(),
                q.budgetPolicyVersion(), q.scopeConsentVersion(), true);
        assertEquals("preview_near_expiry",
                assertThrows(AiFailure.class, () -> service.create(preview, () -> fresh)).code());
        assertEquals(budgets, jdbc.queryForList("SELECT * FROM " + ai + ".budget ORDER BY scope,scope_key"));
        assertEquals(1, count("job"));
    }
    @Test
    void replayRemainsPrivateAndExpiredResultNeverBecomesReadable() {
        var q = request();
        service.create(preview, () -> q);
        var d = claim(q.operationId());
        var p = store.preview(1, preview, false);
        var selected = AiBlocks.select(AiBlocks.build(p.preview().extraction(), p.expires()), q.selection());
        var reply = new AiProvider.Reply("OK",
                new String(AiBlocksOutputTest.output(selected, ""), StandardCharsets.UTF_8), "stop", "TEST", 12, 5, 0);
        var result = service.transaction(() -> store.reconstruct(d, reply));
        service.transaction(() -> {
            store.finish(d, reply, result);
            return null;
        });
        jdbc.update(
                "UPDATE " + app
                        + ".knowledge_import_session SET expires_at=clock_timestamp()+interval '64 seconds' WHERE id=?",
                preview);
        assertEquals(true, service.create(preview, () -> q).value().get("contentAvailable"));
        jdbc.update(
                "UPDATE " + app
                        + ".knowledge_import_session SET expires_at=clock_timestamp()-interval '1 second' WHERE id=?",
                preview);
        var replay = service.create(preview, () -> q);
        assertTrue(replay.replayed());
        assertEquals(false, replay.value().get("contentAvailable"));
        assertEquals(false, replay.value().get("applyEligible"));
        assertNull(replay.value().get("result"));
        actor(2, Role.ADMIN);
        assertEquals(404, assertThrows(AiFailure.class, () -> service.create(preview, () -> q)).status());
        assertEquals(1, count("job"));
        assertEquals(1, count("attempt"));
    }
}
