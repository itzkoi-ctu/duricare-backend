package ctu.project.DuriCare.knowledge.governance;

import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

import static ctu.project.DuriCare.knowledge.governance.PublicationWork.*;

/**
 * No network under a PG transaction; bounded workers and per-call deadlines.
 */
@Service
@ConditionalOnProperty(name = "knowledge.publication.worker-enabled", havingValue = "true")
@lombok.extern.slf4j.Slf4j
public class PublicationWorkerService implements IPublicationWorkerService, InitializingBean {
    private final PublicationWorkerStore store;
    private final PublicationConfig config;
    private final PublicationSchema schema;
    private final ObjectProvider<PublicationEmbeddingPort> embeddings;
    private final ObjectProvider<PublicationVectorPort> vectors;
    private final UUID owner = UUID.randomUUID();
    private final AtomicBoolean ticking = new AtomicBoolean();
    private final AtomicBoolean started = new AtomicBoolean();
    private final ScheduledThreadPoolExecutor poller = scheduler("publication-poll");
    private final ScheduledThreadPoolExecutor reconciler = scheduler("publication-reconcile");
    private final ThreadPoolExecutor network = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS, new SynchronousQueue<>(), r -> {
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

    public PublicationWorkerService(PublicationWorkerStore store, PublicationConfig config, PublicationSchema schema,
                                    ObjectProvider<PublicationEmbeddingPort> embeddings, ObjectProvider<PublicationVectorPort> vectors) {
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
        if (e == null || v == null || !config.fingerprint().equals(e.fingerprint()) || !config.fingerprint().equals(v.fingerprint()))
            throw new IllegalStateException("PUBLICATION_WORKER_BINDINGS_NOT_READY");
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
            if (failed.getCause() instanceof Failure controlled) throw controlled;
            throw new Failure(timeoutCode, false);
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        if (!started.compareAndSet(false, true)) return;
        // Keep long provider waits off the application's IoT/Agent scheduler.
        poller.scheduleWithFixedDelay(this::tick, 60, 60, TimeUnit.SECONDS);
        reconciler.scheduleWithFixedDelay(this::reconcile, 60, 60, TimeUnit.SECONDS);
    }

    void reconcile() {
        try {
            config.requireApi();
            schema.requireWorkerReady();
            log.info("Publication reconciliation expired={} resumed={} cleanupQueued={}", store.expireLeases(), store.resumeWaiting(), store.reconcileOrphans());
        } catch (Exception failure) {
            log.error("Publication reconciliation unavailable type={}", failure.getClass().getSimpleName());
        }
    }

    @Override
    public void tick() {
        if (!ticking.compareAndSet(false, true)) return;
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

    void heartbeat(Lease l, AtomicBoolean lost) {
        try {
            if (store.renew(l) == PublicationWorkerStore.Renewal.LOST) lost.set(true);
        } catch (Exception failure) {
            lost.set(true);
        }
    }

    void execute(Lease l) {
        var lost = new AtomicBoolean();
        var renew = heartbeat.scheduleWithFixedDelay(() -> heartbeat(l, lost), 30, 30, TimeUnit.SECONDS);
        try {
            var e = embeddings.getObject();
            var v = vectors.getObject();
            if (!l.fingerprint().equals(config.fingerprint()) || !l.fingerprint().equals(e.fingerprint()) || !l.fingerprint().equals(v.fingerprint()))
                throw new Failure("FINGERPRINT_MISMATCH", true);
            if (!store.snapshotValid(l)) throw new Failure("INELIGIBLE_SNAPSHOT", true);
            var collection = call(v::describe, "VECTOR_UNAVAILABLE");
            if (collection == null || !collection.name().equals(l.fingerprint().collection()) || collection.dimension() != l.fingerprint().dimension() || !"COSINE".equals(collection.distance()))
                throw new Failure("FINGERPRINT_MISMATCH", true);
            if (l.kind().equals("CLEANUP")) {
                for (UUID run : l.cleanupRuns()) {
                    if (lost.get() || !store.progress(l, "CLEANUP")) return;
                    call(() -> {
                        v.deleteNamespace(l.publicationId(), run);
                        return true;
                    }, "CLEANUP_FAILED");
                    if (call(() -> v.countNamespace(l.publicationId(), run), "CLEANUP_FAILED") != 0L)
                        throw new Failure("CLEANUP_FAILED", false);
                }
                if (!lost.get()) store.complete(l, PublicationWorkerVerification.cleanupReceipt(l, true));
                return;
            }
            if (!store.progress(l, "EMBED")) return;
            var points = new ArrayList<Point>();
            for (var chunk : PublicationWorkerVerification.chunks(l)) {
                if (lost.get() || !store.progress(l, "EMBED")) return;
                float[] vector = call(() -> e.embed((String) chunk.get("content")), "EMBEDDING_TIMEOUT");
                points.add(PublicationWorkerVerification.point(l, chunk, vector));
            }
            if (lost.get() || !store.progress(l, "INDEX")) return;
            call(() -> {
                v.upsert(l.publicationId(), l.runId(), List.copyOf(points));
                return true;
            }, "VECTOR_UNAVAILABLE");
            if (lost.get() || !store.progress(l, "VERIFY")) return;
            var read = call(() -> v.read(l.publicationId(), l.runId(), points.stream().map(Point::id).toList()), "VECTOR_UNAVAILABLE");
            long count = call(() -> v.countNamespace(l.publicationId(), l.runId()), "VECTOR_UNAVAILABLE");
            var receipt = PublicationWorkerVerification.verify(l, points, read, count);
            if (!lost.get()) store.complete(l, receipt);
        } catch (Failure controlled) {
            if (!lost.get()) store.fail(l, controlled.code(), controlled.permanent());
        } catch (Exception failure) {
            if (!lost.get()) store.fail(l, l.kind().equals("CLEANUP") ? "CLEANUP_FAILED" : "VECTOR_UNAVAILABLE", false);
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
