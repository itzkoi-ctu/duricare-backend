package ctu.project.DuriCare.knowledge.importing;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.concurrent.*;
/** Bounded privacy sweep; no external queue and no unbounded deletion. */
public final class ImportJanitor implements AutoCloseable {
    private final ScheduledExecutorService timer=Executors.newSingleThreadScheduledExecutor(r->{var t=new Thread(r,"knowledge-import-retention");t.setDaemon(true);return t;});
    private final Runnable sweep;
    public ImportJanitor(ImportStore store,ImportPrivateRoot root,TransactionTemplate tx){
        sweep=()->{root.sweep();tx.execute(t->{store.jdbc.update("UPDATE "+store.table("session")+" SET state='EXPIRED' WHERE id IN(SELECT id FROM "+store.table("session")+" WHERE state='READY' AND expires_at<=clock_timestamp() ORDER BY expires_at,id LIMIT 100 FOR UPDATE SKIP LOCKED)");store.jdbc.update("DELETE FROM "+store.table("session")+" WHERE id IN(SELECT id FROM "+store.table("session")+" WHERE state<>'READY' AND purge_after<=clock_timestamp() ORDER BY purge_after,id LIMIT 100 FOR UPDATE SKIP LOCKED)");return null;});};
    }
    public void start(){sweep.run();timer.scheduleWithFixedDelay(()->{try{sweep.run();}catch(RuntimeException ignored){/* Storage failures quarantine the root; database operations fail closed. */}},60,60,TimeUnit.SECONDS);}
    @Override public void close(){timer.shutdownNow();try{if(!timer.awaitTermination(2,TimeUnit.SECONDS))throw new ImportFailure(503,"import_cleanup_failed");}catch(InterruptedException e){Thread.currentThread().interrupt();throw new ImportFailure(503,"import_cleanup_failed");}}
}
