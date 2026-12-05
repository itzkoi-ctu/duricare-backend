package ctu.project.duricare.knowledge.importing;

import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import ctu.project.duricare.knowledge.importing.config.ImportPrivateRoot;
import ctu.project.duricare.knowledge.importing.config.ImportProperties;
import ctu.project.duricare.knowledge.importing.config.ImportTopology;
import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.service.ImportAdmission;
import ctu.project.duricare.knowledge.importing.service.ImportPolicy;
import ctu.project.duricare.testing.TestDatabaseGuard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(TestDatabaseGuard.class)
class ImportAdmissionPgTest {
    private String url, user, password;
    private ImportTopology topology;
    private ImportProperties.Admission config;
    private DriverManagerDataSource normal;
    @BeforeEach
    void fixture() {
        TestDatabaseGuard.validateConfigured();
        url = System.getenv("IOTLAB_TEST_DB_URL");
        user = System.getenv("IOTLAB_TEST_DB_USERNAME");
        password = System.getenv("IOTLAB_TEST_DB_PASSWORD");
        assertTrue(url.startsWith("jdbc:postgresql://127.0.0.1:"));
        assertTrue(url.endsWith("/knowledge_import_test"));
        config = new ImportProperties.Admission();
        config.setJdbcUrl(url);
        config.setUsername(user);
        config.setPassword(password);
        topology = new ImportTopology(1L, "DIRECT", "TEST_OWNED_LOCAL", "knowledge_import_test",
                "import_admission_fixture", ImportPolicy.sha(url), ImportPolicy.sha(user), "2026-11-09T11:45:29Z",
                "TEST_OPERATOR", "TEST_NOT_LIVE_APPROVAL", "TEST_FIXTURE_ONLY", "loopback-fixture");
        normal = new DriverManagerDataSource(url, user, password);
    }
    private ImportAdmission coordinator() {
        return new ImportAdmission(() -> DriverManager.getConnection(url, topology.driverProperties(config)), topology);
    }
    private static int pid(ImportAdmission.Lease lease) {
        return lease.finish(c -> {
            try (var s = c.createStatement(); var r = s.executeQuery("SELECT pg_backend_pid()")) {
                r.next();
                return r.getInt(1);
            }
        });
    }
    private boolean backendExists(int pid) throws Exception {
        try (var c = normal.getConnection();
                var s = c.prepareStatement("SELECT EXISTS(SELECT FROM pg_stat_activity WHERE pid=?)")) {
            s.setInt(1, pid);
            try (var r = s.executeQuery()) {
                r.next();
                return r.getBoolean(1);
            }
        }
    }
    @Test
    void independentReplicasSerializeSameActorAndAllowDifferentActor() {
        try (var a = coordinator(); var b = coordinator()) {
            var held = a.acquire(101);
            assertEquals(429, assertThrows(ImportFailure.class, () -> b.acquire(101)).status());
            try (var other = b.acquire(102)) {
                assertTrue(pid(other) > 0);
            }
            held.close();
            try (var next = b.acquire(101)) {
                assertTrue(pid(next) > 0);
            }
        }
    }
    @Test
    void heartbeatDoesNotReenterAndCloseEndsPhysicalSession() throws Exception {
        try (var a = coordinator()) {
            var lease = a.acquire(103);
            int id = pid(lease);
            Thread.sleep(2200);
            lease.check();
            lease.close();
            for (int i = 0; i < 10 && backendExists(id); i++) {
                Thread.sleep(50);
            }
            assertFalse(backendExists(id));
            a.requireHealthy();
            try (var next = a.acquire(103)) {
                assertNotEquals(id, pid(next));
            }
        }
    }
    @Test
    void sameConnectionTransactionAndRollbackDoNotUnlockActor() {
        try (var a = coordinator(); var b = coordinator(); var lease = a.acquire(104)) {
            int before = pid(lease);
            assertThrows(IllegalStateException.class, () -> lease.finish(c -> {
                throw new IllegalStateException("TEST rollback");
            }));
            assertEquals(before, pid(lease));
            assertEquals(429, assertThrows(ImportFailure.class, () -> b.acquire(104)).status());
        }
    }
    @Test
    void directAndNormalChannelObserveSameRandomReadinessLock() {
        try (var a = coordinator(); var lease = a.acquire(105)) {
            lease.verifyNormalChannel(normal);
            assertTrue(pid(lease) > 0);
        }
    }
    @Test
    void wrongNormalDatabaseRefusedAndProbeReleased() {
        try (var a = coordinator(); var lease = a.acquire(106)) {
            var wrong = new DriverManagerDataSource(url.replace("/knowledge_import_test", "/postgres"), user, password);
            assertEquals(503, assertThrows(ImportFailure.class, () -> lease.verifyNormalChannel(wrong)).status());
        }
    }
    @Test
    void localCapacityDeniedBeforeOpeningThirdConnection() {
        AtomicInteger opened = new AtomicInteger();
        try (var a = new ImportAdmission(() -> {
            opened.incrementAndGet();
            return normal.getConnection();
        }, topology); var first = a.acquire(107); var second = a.acquire(108)) {
            assertEquals(429, assertThrows(ImportFailure.class, () -> a.acquire(109)).status());
            assertEquals(2, opened.get());
        }
    }
    @Test
    void deadSessionCannotFinalizeOrReconnect() throws Exception {
        var a = coordinator();
        var lease = a.acquire(110);
        int id = pid(lease);
        try (var c = normal.getConnection(); var s = c.prepareStatement("SELECT pg_terminate_backend(?)")) {
            s.setInt(1, id);
            try (var r = s.executeQuery()) {
                assertTrue(r.next() && r.getBoolean(1));
            }
        }
        assertEquals(503, assertThrows(ImportFailure.class, () -> pid(lease)).status());
        try {
            lease.close();
        } catch (ImportFailure expected) {
            assertEquals(503, expected.status());
        }
        try (var b = coordinator(); var next = b.acquire(110)) {
            assertNotEquals(id, pid(next));
        }
        try {
            a.close();
        } catch (ImportFailure expected) {
            assertEquals(503, expected.status());
        }
    }
    @Test
    void databaseCapacityFailureSafeAndNoFallback() {
        AtomicInteger attempts = new AtomicInteger();
        try (var a = new ImportAdmission(() -> {
            attempts.incrementAndGet();
            throw new SQLException("TEST synthetic capacity", "53300");
        }, topology)) {
            var failure = assertThrows(ImportFailure.class, () -> a.acquire(111));
            assertEquals(503, failure.status());
            assertEquals("import_worker_unavailable", failure.code());
            assertEquals(1, attempts.get());
        }
    }
    @Test
    void healthyPgExpiresAbandonedDirectSessionWithinSevenSeconds() throws Exception {
        try (var c = DriverManager.getConnection(url, topology.driverProperties(config))) {
            int id;
            try (var s = c.createStatement();
                    var r = s.executeQuery("SELECT pg_backend_pid(),pg_try_advisory_lock(7347382923321::bigint)")) {
                r.next();
                id = r.getInt(1);
                assertTrue(r.getBoolean(2));
            }
            long start = System.nanoTime();
            while (backendExists(id) && Duration.ofNanos(System.nanoTime() - start).toMillis() < 7000) {
                Thread.sleep(100);
            }
            assertFalse(backendExists(id));
        }
    }
    @Test
    void commitAcknowledgementLossDoesNotReconnectOrRepeatCommittedWrite() throws Exception {
        AtomicInteger opened = new AtomicInteger(), commits = new AtomicInteger();
        String schema = "test_import_ack_" + UUID.randomUUID().toString().replace("-", "");
        try (var c = normal.getConnection(); var s = c.createStatement()) {
            s.execute("CREATE SCHEMA " + schema);
            s.execute("CREATE TABLE " + schema + ".receipt(id integer PRIMARY KEY)");
        }
        try (var a = new ImportAdmission(() -> {
            opened.incrementAndGet();
            Connection real = DriverManager.getConnection(url, topology.driverProperties(config));
            return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                    new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                        try {
                            Object result = method.invoke(real, args);
                            if (method.getName().equals("commit") && commits.incrementAndGet() == 1) {
                                throw new SQLException("TEST lost commit acknowledgement", "08006");
                            }
                            return result;
                        } catch (InvocationTargetException e) {
                            throw e.getCause();
                        }
                    });
        }, topology)) {
            var lease = a.acquire(112);
            assertEquals(503, assertThrows(ImportFailure.class, () -> lease.finish(c -> {
                try (var s = c.createStatement()) {
                    s.execute("INSERT INTO " + schema + ".receipt VALUES(1)");
                }
                return null;
            })).status());
            lease.close();
            try (var c = normal.getConnection();
                    var s = c.createStatement();
                    var r = s.executeQuery("SELECT count(*) FROM " + schema + ".receipt")) {
                r.next();
                assertEquals(1, r.getInt(1));
            }
            assertEquals(1, opened.get());
            assertEquals(1, commits.get());
        }
    }
    @Test
    void quarantineCannotBeClearedByLaterScratchCleanup() throws Exception {
        var a = coordinator();
        var lease = a.acquire(113);
        int id = pid(lease);
        lease.resourcesClean(false);
        lease.quarantine();
        lease.resourcesClean(true);
        assertEquals(503, assertThrows(ImportFailure.class, lease::close).status());
        assertThrows(ImportFailure.class, a::requireHealthy);
        assertFalse(backendExists(id));
        a.close();
    }
    @Test
    void receptionHoldsSessionLockWithoutOpenRowTransaction() throws Exception {
        try (var a = coordinator(); var lease = a.acquire(114)) {
            int id = pid(lease);
            try (var c = normal.getConnection();
                    var s = c.prepareStatement(
                            "SELECT state='idle' AND xact_start IS NULL FROM pg_stat_activity WHERE pid=?")) {
                s.setInt(1, id);
                try (var r = s.executeQuery()) {
                    r.next();
                    assertTrue(r.getBoolean(1));
                }
            }
        }
    }
    @Test
    void unconfirmedUnlockResponseClosesPhysicalSessionButQuarantinesSlot() throws Exception {
        AtomicInteger attempts = new AtomicInteger();
        var coordinator = new ImportAdmission(() -> {
            attempts.incrementAndGet();
            Connection real = DriverManager.getConnection(url, topology.driverProperties(config));
            return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                    new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                        try {
                            Object value = method.invoke(real, args);
                            if (method.getName().equals("prepareStatement")
                                    && args[0].equals("SELECT pg_advisory_unlock(?)")) {
                                PreparedStatement actual = (PreparedStatement) value;
                                return Proxy.newProxyInstance(PreparedStatement.class.getClassLoader(),
                                        new Class<?>[]{PreparedStatement.class}, (ps, m, a) -> {
                                            try {
                                                Object result = m.invoke(actual, a);
                                                if (m.getName().equals("executeQuery")) {
                                                    ResultSet rows = (ResultSet) result;
                                                    return Proxy.newProxyInstance(ResultSet.class.getClassLoader(),
                                                            new Class<?>[]{ResultSet.class}, (rs, rm, ra) -> {
                                                                if (rm.getName().equals("getBoolean")) {
                                                                    return false;
                                                                }
                                                                try {
                                                                    return rm.invoke(rows, ra);
                                                                } catch (InvocationTargetException e) {
                                                                    throw e.getCause();
                                                                }
                                                            });
                                                }
                                                return result;
                                            } catch (InvocationTargetException e) {
                                                throw e.getCause();
                                            }
                                        });
                            }
                            return value;
                        } catch (InvocationTargetException e) {
                            throw e.getCause();
                        }
                    });
        }, topology);
        var lease = coordinator.acquire(115);
        int id = pid(lease);
        assertEquals(503, assertThrows(ImportFailure.class, lease::close).status());
        assertFalse(backendExists(id));
        assertThrows(ImportFailure.class, () -> coordinator.acquire(116));
        assertEquals(1, attempts.get());
        try (var independent = coordinator(); var next = independent.acquire(115)) {
            assertTrue(pid(next) > 0);
        }
        coordinator.close();
    }
    @Test
    void wrongNormalRoleAndExhaustedNormalPoolNeverReplaceOwnedSession() throws Exception {
        try (var a = coordinator(); var lease = a.acquire(117)) {
            var browser = new DriverManagerDataSource(url, "test_import_browser", "TEST_ONLY_IMPORT_BROWSER");
            assertEquals(503, assertThrows(ImportFailure.class, () -> lease.verifyNormalChannel(browser)).status());
        }
        AtomicInteger opened = new AtomicInteger();
        try (var a = new ImportAdmission(() -> {
            opened.incrementAndGet();
            return DriverManager.getConnection(url, topology.driverProperties(config));
        }, topology); var lease = a.acquire(118)) {
            var exhausted = new DriverManagerDataSource() {
                @Override
                public Connection getConnection() throws SQLException {
                    throw new SQLException("TEST main pool exhausted", "53300");
                }
            };
            assertEquals(503, assertThrows(ImportFailure.class, () -> lease.verifyNormalChannel(exhausted)).status());
            assertEquals(1, opened.get());
        }
    }
    @Test
    void unconfirmedChildCannotReleasePermitOrRootOwnership() throws Exception {
        var temp = Files.createTempDirectory("test-import-unreaped-");
        try (var a = coordinator();
                var root = new ImportPrivateRoot(temp.resolve("root"), Path.of("unused-application"))) {
            var task = root.create();
            var lease = a.acquire(119);
            var child = new UnreapedChild();
            lease.resourcesClean(false);
            lease.child(child);
            task.child(child);
            assertEquals(503, assertThrows(ImportFailure.class, task::close).status());
            assertEquals(503, assertThrows(ImportFailure.class, lease::close).status());
            assertThrows(ImportFailure.class,
                    () -> new ImportPrivateRoot(temp.resolve("root"), Path.of("unused-application")));
            assertThrows(ImportFailure.class, a::requireHealthy);
            child.alive = false;
            task.close();
            lease.resourcesClean(true);
            assertThrows(ImportFailure.class, a::requireHealthy);
        }
    }
    static final class UnreapedChild extends Process {
        volatile boolean alive = true;
        public OutputStream getOutputStream() {
            return OutputStream.nullOutputStream();
        }
        public InputStream getInputStream() {
            return InputStream.nullInputStream();
        }
        public InputStream getErrorStream() {
            return InputStream.nullInputStream();
        }
        public int waitFor() {
            return 0;
        }
        public boolean waitFor(long n, TimeUnit unit) {
            return !alive;
        }
        public int exitValue() {
            if (alive) {
                throw new IllegalThreadStateException();
            }
            return 0;
        }
        public void destroy() {
        }
        public Process destroyForcibly() {
            return this;
        }
        public boolean isAlive() {
            return alive;
        }
    }
}
