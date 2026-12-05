package ctu.project.duricare.knowledge.importing.worker;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.knowledge.importing.config.ImportPrivateRoot;
import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.repository.ImportStore;

/** Bounded privacy sweep; no external queue and no unbounded deletion. */
public final class ImportJanitor implements AutoCloseable {
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(r -> {
        var t = new Thread(r, "knowledge-import-retention");
        t.setDaemon(true);
        return t;
    });
    private final Runnable sweep;
    public ImportJanitor(ImportStore store, ImportPrivateRoot root, TransactionTemplate tx) {
        sweep = () -> {
            root.sweep();
            tx.execute(t -> {
                store.sweepExpired();
                return null;
            });
        };
    }
    public void start() {
        sweep.run();
        timer.scheduleWithFixedDelay(() -> {
            try {
                sweep.run();
            } catch (RuntimeException ignored) {
                /* Storage failures quarantine the root; database operations fail closed. */}
        }, 60, 60, TimeUnit.SECONDS);
    }
    @Override
    public void close() {
        timer.shutdownNow();
        try {
            if (!timer.awaitTermination(2, TimeUnit.SECONDS)) {
                throw new ImportFailure(503, "import_cleanup_failed");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ImportFailure(503, "import_cleanup_failed");
        }
    }
}
