package ctu.project.duricare.knowledge.publication.worker;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

import jakarta.annotation.PreDestroy;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import ctu.project.duricare.knowledge.publication.config.PublicationConfig;
import ctu.project.duricare.knowledge.publication.port.PublicationEmbeddingPort;
import ctu.project.duricare.knowledge.publication.port.PublicationVectorPort;
import ctu.project.duricare.knowledge.publication.repository.PublicationSchema;
import ctu.project.duricare.knowledge.publication.repository.PublicationWorkerStore;
import ctu.project.duricare.knowledge.publication.service.PublicationWorkerVerification;

import static ctu.project.duricare.knowledge.publication.dto.PublicationWork.Failure;
import static ctu.project.duricare.knowledge.publication.dto.PublicationWork.Lease;
import static ctu.project.duricare.knowledge.publication.dto.PublicationWork.Point;

/**
 * No network under a PG transaction; bounded workers and per-call deadlines.
 */
@Service
@ConditionalOnProperty(name = "knowledge.publication.worker-enabled", havingValue = "true")
@Slf4j
public class PublicationWorkerService implements IPublicationWorkerService, InitializingBean {
    private final PublicationWorkerStore store;
    private final PublicationConfig config;
    private final PublicationSchema schema;
    private final ObjectProvider<PublicationEmbeddingPort> embeddings;
    private final ObjectProvider<PublicationVectorPort> vectors;
    private final OrphanProbeWindow orphanProbes;
    private final AtomicBoolean reconciling = new AtomicBoolean();
    private final UUID owner = UUID.randomUUID();
    private final AtomicBoolean ticking = new AtomicBoolean();
    private final AtomicBoolean started = new AtomicBoolean();
    private final ScheduledThreadPoolExecutor poller = scheduler("publication-poll");
    private final ScheduledThreadPoolExecutor reconciler = scheduler("publication-reconcile");
    private final ThreadPoolExecutor network = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS,
            new SynchronousQueue<>(), r -> {
                var t = new Thread(r, "publication-network");
                t.setDaemon(true);
                return t;
            }, new ThreadPoolExecutor.AbortPolicy());
    private final ScheduledExecutorService heartbeat = Executors.newSingleThreadScheduledExecutor(r -> {
        var t = new Thread(r, "publication-lease");
        t.setDaemon(true);
        return t;
    });

    private static ScheduledThreadPoolExecutor scheduler(String name) {
        var executor = new ScheduledThreadPoolExecutor(1, r -> {
            var thread = new Thread(r, name);
            thread.setDaemon(true);
            return thread;
        });
        executor.setRemoveOnCancelPolicy(true);
        return executor;
    }

    @Autowired
    public PublicationWorkerService(PublicationWorkerStore store, PublicationConfig config, PublicationSchema schema,
            ObjectProvider<PublicationEmbeddingPort> embeddings, ObjectProvider<PublicationVectorPort> vectors) {
        this(store, config, schema, embeddings, vectors, new OrphanProbeWindow(System::nanoTime));
    }

    PublicationWorkerService(PublicationWorkerStore store, PublicationConfig config, PublicationSchema schema,
            ObjectProvider<PublicationEmbeddingPort> embeddings, ObjectProvider<PublicationVectorPort> vectors,
            OrphanProbeWindow orphanProbes) {
        this.orphanProbes = orphanProbes;
        this.store = store;
        this.config = config;
        this.schema = schema;
        this.embeddings = embeddings;
        this.vectors = vectors;
    }

    @Override
    public void afterPropertiesSet() {
        config.requireApi();
        schema.requireWorkerReady();
        // Deliberate release gate: adapters must be explicitly supplied and verified;
        // never borrow the legacy VectorStore or assume a mutable provider revision.
        // A @Primary marker must not hide a duplicate publication capability.
        var allEmbeddings = embeddings.stream().toList();
        var allVectors = vectors.stream().toList();
        var e = allEmbeddings.size() == 1 ? allEmbeddings.get(0) : null;
        var v = allVectors.size() == 1 ? allVectors.get(0) : null;
        if (e == null || v == null || !config.fingerprint().equals(e.fingerprint())
                || !config.fingerprint().equals(v.fingerprint())) {
            throw new IllegalStateException("PUBLICATION_WORKER_BINDINGS_NOT_READY");
        }
    }

    private <T> T call(Callable<T> action, String timeoutCode) {
        Future<T> task;
        try {
            task = network.submit(action);
        } catch (RejectedExecutionException full) {
            throw new Failure(timeoutCode, false);
        }
        try {
            return task.get(30, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            task.cancel(true);
            Thread.currentThread().interrupt();
            throw new Failure(timeoutCode, false);
        } catch (TimeoutException timeout) {
            task.cancel(true);
            throw new Failure(timeoutCode, false);
        } catch (ExecutionException failed) {
            if (failed.getCause() instanceof Failure controlled) {
                throw controlled;
            }
            throw new Failure(timeoutCode, false);
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        if (!started.compareAndSet(false, true)) {
            return;
        }
        // Keep long provider waits off the application's IoT/Agent scheduler.
        poller.scheduleWithFixedDelay(this::tick, 60, 60, TimeUnit.SECONDS);
        reconciler.scheduleWithFixedDelay(this::reconcile, 60, 60, TimeUnit.SECONDS);
    }

    void reconcile() {
        if (!reconciling.compareAndSet(false, true)) {
            return;
        }
        try {
            config.requireApi();
            schema.requireWorkerReady();
            log.info("Publication reconciliation expired={} resumed={} cleanupQueued={}", store.expireLeases(),
                    store.resumeWaiting(), probeOrphans());
        } catch (Exception failure) {
            log.error("Publication reconciliation unavailable type={}", failure.getClass().getSimpleName());
        } finally {
            reconciling.set(false);
        }
    }

    private int probeOrphans() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Orphan probe requires no transaction");
        }
        var recent = orphanProbes.recent();
        int capacity = Math.min(4, orphanProbes.remaining());
        if (capacity == 0) {
            return 0;
        }
        var hints = store.orphanCandidates(recent, orphanProbes.cursor(), capacity, orphanProbes.runCursors());
        if (hints.isEmpty()) {
            orphanProbes.rewind();
            return 0;
        }
        var vector = vectors.getObject();
        if (!config.fingerprint().equals(vector.fingerprint())) {
            throw new Failure("FINGERPRINT_MISMATCH", true);
        }
        int queued = 0;
        for (var hint : hints) {
            // Count calls are outside PG transactions/locks. Failed probes are throttled too,
            // but are never reported as EMPTY, cleanup success, or an eligibility decision.
            orphanProbes.attempted(hint);
            try {
                long count = call(() -> vector.countNamespace(hint.publicationId(), hint.runId()), "VECTOR_UNAVAILABLE");
                if (count < 0) {
                    throw new Failure("VECTOR_UNAVAILABLE", false);
                }
                boolean enqueued = count > 0 && store.enqueueOrphanCleanup(hint);
                if (enqueued) {
                    queued++;
                }
                log.info("Publication orphan probe outcome={} queued={} publication={} run={}",
                        count == 0 ? "EMPTY" : "PRESENT", enqueued, hint.publicationId(), hint.runId());
            } catch (Exception unavailable) {
                log.warn("Publication orphan probe outcome=UNAVAILABLE type={} publication={} run={}",
                        unavailable.getClass().getSimpleName(), hint.publicationId(), hint.runId());
                if (Thread.currentThread().isInterrupted()) {
                    break;
                }
            }
        }
        return queued;
    }

    @Override
    public void tick() {
        if (!ticking.compareAndSet(false, true)) {
            return;
        }
        try {
            config.requireApi();
            schema.requireWorkerReady();
            int claimed = 0;
            for (UUID id : store.candidates()) {
                var lease = store.claim(id, owner);
                if (lease != null) {
                    claimed++;
                    execute(lease);
                }
            }
            log.info("Publication worker tick claimed={}", claimed);
        } catch (Exception failure) {
            // No raw provider exception/SQL/private projection in logs.
            log.error("Publication worker tick unavailable type={}", failure.getClass().getSimpleName());
        } finally {
            ticking.set(false);
        }
    }

    enum Stage {
        BINDINGS, SNAPSHOT, DESCRIBE, CLEANUP, EMBED, UPSERT, READ, COUNT, VERIFY, COMPLETE, HEARTBEAT
    }

    private static void diagnostic(Lease lease, Stage stage, Throwable failure, String code) {
        String state = "NONE";
        Throwable current = failure;
        for (int i = 0; current != null && i < 12; i++, current = current.getCause()) {
            if (current instanceof SQLException sql && sql.getSQLState() != null
                    && sql.getSQLState().matches("[A-Z0-9]{5}")) {
                state = sql.getSQLState();
            }
        }
        log.warn("Publication failure stage={} type={} sqlState={} code={} job={} run={}", stage,
                failure.getClass().getName(), state, code, lease.jobId(), lease.runId());
    }

    void heartbeat(Lease l, AtomicBoolean lost) {
        try {
            if (store.renew(l) == PublicationWorkerStore.Renewal.LOST) {
                lost.set(true);
            }
        } catch (Exception failure) {
            diagnostic(l, Stage.HEARTBEAT, failure, "LEASE_RENEWAL_FAILED");
            lost.set(true);
        }
    }

    void execute(Lease l) {
        var lost = new AtomicBoolean();
        Stage stage = Stage.BINDINGS;
        var renew = heartbeat.scheduleWithFixedDelay(() -> heartbeat(l, lost), 30, 30, TimeUnit.SECONDS);
        try {
            var e = embeddings.getObject();
            var v = vectors.getObject();
            if (!l.fingerprint().equals(config.fingerprint()) || !l.fingerprint().equals(e.fingerprint())
                    || !l.fingerprint().equals(v.fingerprint())) {
                throw new Failure("FINGERPRINT_MISMATCH", true);
            }
            stage = Stage.SNAPSHOT;
            if (!store.snapshotValid(l)) {
                throw new Failure("INELIGIBLE_SNAPSHOT", true);
            }
            stage = Stage.DESCRIBE;
            var collection = call(v::describe, "VECTOR_UNAVAILABLE");
            if (collection == null || !collection.name().equals(l.fingerprint().collection())
                    || collection.dimension() != l.fingerprint().dimension()
                    || !"COSINE".equals(collection.distance())) {
                throw new Failure("FINGERPRINT_MISMATCH", true);
            }
            if (l.kind().equals("CLEANUP")) {
                stage = Stage.CLEANUP;
                for (UUID run : l.cleanupRuns()) {
                    if (lost.get() || !store.progress(l, "CLEANUP")) {
                        return;
                    }
                    call(() -> {
                        v.deleteNamespace(l.publicationId(), run);
                        return true;
                    }, "CLEANUP_FAILED");
                    if (call(() -> v.countNamespace(l.publicationId(), run), "CLEANUP_FAILED") != 0L) {
                        throw new Failure("CLEANUP_FAILED", false);
                    }
                }
                stage = Stage.COMPLETE;
                if (!lost.get()) {
                    store.complete(l, PublicationWorkerVerification.cleanupReceipt(l, true));
                }
                return;
            }
            stage = Stage.EMBED;
            if (!store.progress(l, "EMBED")) {
                return;
            }
            var points = new ArrayList<Point>();
            for (var chunk : PublicationWorkerVerification.chunks(l)) {
                if (lost.get() || !store.progress(l, "EMBED")) {
                    return;
                }
                float[] vector = call(() -> e.embed((String) chunk.get("content")), "EMBEDDING_TIMEOUT");
                points.add(PublicationWorkerVerification.point(l, chunk, vector));
            }
            if (lost.get() || !store.progress(l, "INDEX")) {
                return;
            }
            stage = Stage.UPSERT;
            call(() -> {
                v.upsert(l.publicationId(), l.runId(), List.copyOf(points));
                return true;
            }, "VECTOR_UNAVAILABLE");
            if (lost.get() || !store.progress(l, "VERIFY")) {
                return;
            }
            stage = Stage.READ;
            var read = call(() -> v.read(l.publicationId(), l.runId(), points.stream().map(Point::id).toList()),
                    "VECTOR_UNAVAILABLE");
            stage = Stage.COUNT;
            long count = call(() -> v.countNamespace(l.publicationId(), l.runId()), "VECTOR_UNAVAILABLE");
            stage = Stage.VERIFY;
            var receipt = PublicationWorkerVerification.verify(l, points, read, count);
            stage = Stage.COMPLETE;
            if (!lost.get()) {
                store.complete(l, receipt);
            }
        } catch (Failure controlled) {
            diagnostic(l, stage, controlled, controlled.code());
            if (!lost.get()) {
                store.fail(l, controlled.code(), controlled.permanent());
            }
        } catch (Exception failure) {
            diagnostic(l, stage, failure, l.kind().equals("CLEANUP") ? "CLEANUP_FAILED" : "VECTOR_UNAVAILABLE");
            if (!lost.get()) {
                store.fail(l, l.kind().equals("CLEANUP") ? "CLEANUP_FAILED" : "VECTOR_UNAVAILABLE", false);
            }
        } finally {
            renew.cancel(false);
        }
    }

    @PreDestroy
    public void close() {
        poller.shutdownNow();
        reconciler.shutdownNow();
        heartbeat.shutdownNow();
        network.shutdownNow();
    }
}
