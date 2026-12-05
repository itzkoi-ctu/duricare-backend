package ctu.project.duricare.knowledge.importing.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import javax.sql.DataSource;

import ctu.project.duricare.knowledge.importing.config.ImportTopology;
import ctu.project.duricare.knowledge.importing.exception.ImportFailure;

/** Two owned physical sessions, never application-pool loans. No reconnect/fallback path. */
public final class ImportAdmission implements AutoCloseable {
    @FunctionalInterface
    public interface Connections {
        Connection open() throws SQLException;
    }
    @FunctionalInterface
    public interface Transaction<T> {
        T run(Connection connection) throws Exception;
    }
    private final Connections connections;
    private final ImportTopology topology;
    private final Semaphore slots = new Semaphore(2);
    private final Set<Lease> live = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean healthy = new AtomicBoolean(true);

    public ImportAdmission(Connections connections, ImportTopology topology) {
        this.connections = connections;
        this.topology = topology;
    }
    public void requireHealthy() {
        if (!healthy.get()) {
            throw unavailable();
        }
    }
    private static ImportFailure unavailable() {
        return new ImportFailure(503, "import_worker_unavailable");
    }
    public Lease acquire(long actorId) {
        requireHealthy();
        if (actorId <= 0) {
            throw unavailable();
        }
        if (!slots.tryAcquire()) {
            throw new ImportFailure(429, "import_busy");
        }
        var lease = new Lease(actorId);
        live.add(lease);
        try {
            lease.call(() -> {
                lease.connection = connections.open();
                if (lease.closed.get()) {
                    lease.connection.close();
                    throw unavailable();
                }
                lease.initialize();
                return null;
            }, 3);
            lease.heartbeat = lease.executor.scheduleWithFixedDelay(() -> {
                if (lease.closed.get()) {
                    return;
                }
                try {
                    lease.checkSession();
                } catch (Exception failure) {
                    lease.fence();
                }
            }, 1, 1, TimeUnit.SECONDS);
            return lease;
        } catch (RuntimeException failure) {
            lease.close();
            throw failure;
        }
    }

    public final class Lease implements AutoCloseable {
        private final long actorId;
        private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(r -> {
            var t = new Thread(r, "knowledge-import-session");
            t.setDaemon(true);
            return t;
        });
        private final AtomicBoolean closed = new AtomicBoolean();
        private final AtomicBoolean fenced = new AtomicBoolean();
        private volatile Connection connection;
        private volatile Process child;
        private volatile boolean resourcesClean = true;
        private volatile boolean resourceQuarantined;
        private volatile Runnable cancellation = () -> {
        };
        private ScheduledFuture<?> heartbeat;
        private long key;
        private int pid;
        private boolean locked;
        private Lease(long actorId) {
            this.actorId = actorId;
        }
        public long actorId() {
            return actorId;
        }
        public void resourcesClean(boolean clean) {
            resourcesClean = clean && !resourceQuarantined;
        }
        public void quarantine() {
            resourceQuarantined = true;
            resourcesClean = false;
            healthy.set(false);
            fence();
        }
        public void child(Process value) {
            child = value;
            if (fenced.get() && value.isAlive()) {
                value.destroyForcibly();
            }
        }
        public void cancellation(Runnable value) {
            cancellation = value;
        }
        public void check() {
            if (fenced.get() || closed.get() || !healthy.get()) {
                throw unavailable();
            }
        }
        private void fence() {
            fenced.set(true);
            try {
                cancellation.run();
            } catch (RuntimeException ignored) {
            }
            var p = child;
            if (p != null && p.isAlive()) {
                p.destroyForcibly();
            }
        }
        private <T> T call(Callable<T> work, int seconds) {
            Future<T> f = executor.submit(work);
            try {
                return f.get(seconds, TimeUnit.SECONDS);
            } catch (TimeoutException timeout) {
                fence();
                healthy.set(false);
                throw unavailable();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                fence();
                healthy.set(false);
                throw unavailable();
            } catch (ExecutionException failed) {
                if (failed.getCause() instanceof ImportFailure e) {
                    throw e;
                }
                if (failed.getCause() instanceof RuntimeException e) {
                    throw e;
                }
                fence();
                throw unavailable();
            }
        }
        private void initialize() throws SQLException {
            connection.setAutoCommit(true);
            try (var s = connection.createStatement()) {
                s.execute("SET statement_timeout='2s'");
                s.execute("SET idle_session_timeout='5s'");
                s.execute("SET idle_in_transaction_session_timeout='3s'");
                try (var r = s.executeQuery(
                        "SELECT pg_backend_pid(),current_database(),current_user,current_setting('statement_timeout'),current_setting('idle_session_timeout'),current_setting('idle_in_transaction_session_timeout'),pg_is_in_recovery()")) {
                    if (!r.next() || !topology.database().equals(r.getString(2)) || r.getBoolean(7)
                            || !"2s".equals(r.getString(4)) || !"5s".equals(r.getString(5))
                            || !"3s".equals(r.getString(6))) {
                        throw unavailable();
                    }
                    if (!ImportPolicy.sha(r.getString(3)).equals(topology.databaseRoleSha256())) {
                        throw unavailable();
                    }
                    pid = r.getInt(1);
                }
            }
            try (var s = connection.prepareStatement("SELECT hashtextextended(?,0)")) {
                s.setString(1, topology.schema() + ":KNOWLEDGE-IMPORT-001:actor:" + actorId);
                try (var r = s.executeQuery()) {
                    r.next();
                    key = r.getLong(1);
                }
            }
            try (var s = connection.prepareStatement("SELECT pg_try_advisory_lock(?)")) {
                s.setLong(1, key);
                try (var r = s.executeQuery()) {
                    r.next();
                    locked = r.getBoolean(1);
                }
            }
            if (!locked) {
                throw new ImportFailure(429, "import_busy");
            }
        }
        private void checkSession() throws SQLException {
            if (connection == null || connection.isClosed()) {
                throw unavailable();
            }
            try (var s = connection.prepareStatement(
                    "SELECT pg_backend_pid()=?, EXISTS(SELECT FROM pg_locks WHERE locktype='advisory' AND pid=pg_backend_pid() AND database=(SELECT oid FROM pg_database WHERE datname=current_database()) AND classid=?::oid AND objid=?::oid AND objsubid=1 AND granted)")) {
                s.setInt(1, pid);
                s.setLong(2, (key >>> 32) & 0xffffffffL);
                s.setLong(3, key & 0xffffffffL);
                try (var r = s.executeQuery()) {
                    if (!r.next() || !r.getBoolean(1) || !r.getBoolean(2)) {
                        throw unavailable();
                    }
                }
            }
        }
        public <T> T finish(Transaction<T> work) {
            check();
            return call(() -> {
                checkSession();
                check();
                connection.setAutoCommit(false);
                try {
                    T result = work.run(connection);
                    check();
                    connection.commit();
                    return result;
                } catch (Exception failure) {
                    try {
                        connection.rollback();
                    } catch (SQLException ignored) {
                        fence();
                    }
                    if (failure instanceof RuntimeException e) {
                        throw e;
                    }
                    throw unavailable();
                } finally {
                    try {
                        connection.setAutoCommit(true);
                    } catch (SQLException ignored) {
                        fence();
                    }
                }
            }, 5);
        }
        /** Fixture/runtime readiness uses the same owned channel, still never exposes it to callers. */
        public void verifyNormalChannel(DataSource normal) {
            call(() -> {
                int namespace = 0x4b494d50, nonce = ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE);
                boolean probe = false;
                try (var s = connection.prepareStatement("SELECT pg_try_advisory_lock(?,?)")) {
                    s.setInt(1, namespace);
                    s.setInt(2, nonce);
                    try (var r = s.executeQuery()) {
                        r.next();
                        probe = r.getBoolean(1);
                    }
                }
                if (!probe) {
                    throw unavailable();
                }
                try (var c = normal.getConnection();
                        var s = c.prepareStatement(
                                "SELECT current_database(),current_user,EXISTS(SELECT FROM pg_locks WHERE locktype='advisory' AND pid=? AND classid=?::oid AND objid=?::oid AND objsubid=2 AND database=(SELECT oid FROM pg_database WHERE datname=current_database()) AND granted)")) {
                    s.setInt(1, pid);
                    s.setInt(2, namespace);
                    s.setInt(3, nonce);
                    try (var r = s.executeQuery()) {
                        if (!r.next() || !topology.database().equals(r.getString(1))
                                || !ImportPolicy.sha(r.getString(2)).equals(topology.databaseRoleSha256())
                                || !r.getBoolean(3)) {
                            throw unavailable();
                        }
                    }
                } finally {
                    try (var s = connection.prepareStatement("SELECT pg_advisory_unlock(?,?)")) {
                        s.setInt(1, namespace);
                        s.setInt(2, nonce);
                        try (var r = s.executeQuery()) {
                            if (!r.next() || !r.getBoolean(1)) {
                                throw unavailable();
                            }
                        }
                    }
                }
                checkSession();
                return null;
            }, 5);
        }
        @Override
        public void close() {
            if (!closed.compareAndSet(false, true)) {
                return;
            }
            if (heartbeat != null) {
                heartbeat.cancel(false);
            }
            var running = child;
            if (running != null && running.isAlive()) {
                fence();
                running.destroyForcibly();
                try {
                    if (!running.waitFor(2, TimeUnit.SECONDS)) {
                        quarantine();
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    quarantine();
                }
            }
            boolean confirmed = false;
            try {
                confirmed = call(() -> {
                    boolean clean = true;
                    if (connection != null) {
                        try {
                            if (!connection.isClosed()) {
                                if (!connection.getAutoCommit()) {
                                    connection.rollback();
                                }
                                if (locked) {
                                    try (var s = connection.createStatement();
                                            var r = s.executeQuery("SELECT pg_backend_pid()")) {
                                        if (!r.next() || r.getInt(1) != pid) {
                                            throw new SQLException("Admission session changed");
                                        }
                                    }
                                    try (var s = connection.prepareStatement("SELECT pg_advisory_unlock(?)")) {
                                        s.setLong(1, key);
                                        try (var r = s.executeQuery()) {
                                            if (!r.next() || !r.getBoolean(1)) {
                                                clean = false;
                                            }
                                        }
                                    }
                                    if (clean) {
                                        locked = false;
                                        try (var s = connection.createStatement();
                                                var r = s.executeQuery(
                                                        "SELECT EXISTS(SELECT FROM pg_locks WHERE locktype='advisory' AND pid=pg_backend_pid() AND granted)")) {
                                            if (!r.next() || r.getBoolean(1)) {
                                                clean = false;
                                            }
                                        }
                                    }
                                }
                            }
                        } catch (SQLException failure) {
                            clean = false;
                        } finally {
                            try {
                                connection.close();
                            } catch (SQLException failure) {
                                clean = false;
                            }
                        }
                    }
                    return clean;
                }, 5);
            } catch (RuntimeException failure) {
                fence();
            }
            executor.shutdown();
            boolean terminated = false;
            try {
                terminated = executor.awaitTermination(2, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            if (confirmed && terminated && resourcesClean && (child == null || !child.isAlive())) {
                live.remove(this);
                slots.release();
            } else {
                healthy.set(false);
                fence();
                throw unavailable();
            }
        }
    }
    @Override
    public void close() {
        healthy.set(false);
        RuntimeException failure = null;
        for (var lease : List.copyOf(live)) {
            try {
                lease.fence();
                lease.close();
            } catch (RuntimeException e) {
                failure = e;
            }
        }
        if (failure != null) {
            throw failure;
        }
    }
}
