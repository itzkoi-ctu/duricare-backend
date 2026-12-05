package ctu.project.duricare.knowledge.importing.ai.worker;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import ctu.project.duricare.knowledge.importing.ai.client.AiProvider;
import ctu.project.duricare.knowledge.importing.ai.dto.AiJobState;
import ctu.project.duricare.knowledge.importing.ai.dto.AiOutput;
import ctu.project.duricare.knowledge.importing.ai.exception.AiFailure;
import ctu.project.duricare.knowledge.importing.ai.port.AiJobLifecycle;
import ctu.project.duricare.knowledge.importing.ai.repository.AiStore;
import ctu.project.duricare.knowledge.importing.ai.service.AiSuggestionService;

/** Independent finite dispatcher and privacy janitor. Never holds JDBC during model HTTP. */
public final class AiWorker implements AutoCloseable {
    private final AiJobLifecycle service;
    private final Supplier<AiProvider> providers;
    private volatile AiProvider provider;
    private record Flight(long actor, UUID operationId, long epoch) {
    }
    private final ConcurrentMap<Flight, AtomicBoolean> cancellations = new ConcurrentHashMap<>();
    private final ScheduledExecutorService dispatch = executor("knowledge-import-ai-dispatch"),
            janitor = executor("knowledge-import-ai-privacy");
    private static final Logger LOG = LoggerFactory.getLogger(AiWorker.class);
    public AiWorker(AiJobLifecycle service, Supplier<AiProvider> providers) {
        this.service = service;
        this.providers = providers;
        service.cancellation(this::cancel);
    }
    private static ScheduledExecutorService executor(String name) {
        return Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, name);
            t.setDaemon(true);
            return t;
        });
    }
    public void start() {
        if (!service.healthy()) {
            return;
        }
        sweep(); // privacy/recovery precedes any dispatch, including after restart.
        if (!service.healthy()) {
            return;
        }
        janitor.scheduleWithFixedDelay(this::sweep, 30, 30, TimeUnit.SECONDS);
        dispatch.scheduleWithFixedDelay(this::tick, 10, 10, TimeUnit.SECONDS);
    }
    public void cancel(long actor, UUID id) {
        cancellations.forEach((flight, flag) -> {
            if (flight.actor() == actor && flight.operationId().equals(id)) {
                flag.set(true);
            }
        });
    }
    public void tick() {
        if (!service.healthy() || !service.enabled()) {
            return;
        }
        try {
            var due = service.dueJobs();
            for (var hint : due) {
                if (!service.enabled()) {
                    return;
                }
                var d = service.claim(hint);
                if (d != null) {
                    execute(d);
                    return;
                }
            }
        } catch (RuntimeException unsafe) {
            service.failed();
            LOG.warn("Knowledge import AI dispatch unavailable; no automatic retry of an uncertain flight");
        }
    }
    private void execute(AiJobState.Dispatch d) {
        var cancelled = new AtomicBoolean();
        var flight = new Flight(d.job().actor(), d.job().id(), d.epoch());
        cancellations.put(flight, cancelled);
        try {
            // A cancellation committed between reservation and local registration must still fence the call.
            var current = service.currentJob(d);
            if (current == null || !current.state().equals("RUNNING")) {
                cancelled.set(true);
            }
            if (provider == null) {
                provider = providers.get();
            }
            AiProvider.Reply reply = provider.call(d.envelope(), d.repair(), cancelled);
            AiOutput.Result result = null;
            if (reply.disposition().equals("OK")) {
                try {
                    AiProvider.Reply value = reply;
                    result = service.reconstruct(d, value);
                } catch (AiFailure invalid) {
                    // Only typed server identifiers and an allowlisted category may enter this log.
                    // No exception, finish reason, model text or source content is logged.
                    var diagnostic = invalid.diagnostic() == null
                            ? AiFailure.Diagnostic.SOURCE_RECHECK_REJECTED
                            : invalid.diagnostic();
                    LOG.warn("Knowledge import AI validation rejected operation={} attempt={} reason={}", d.job().id(),
                            d.ordinal(), diagnostic);
                    reply = new AiProvider.Reply("INVALID", null, null, reply.returnedModel(), reply.inputTokens(),
                            reply.outputTokens(), 0);
                }
            }
            AiProvider.Reply settled = reply;
            AiOutput.Result validated = result;
            service.finish(d, settled, validated);
        } finally {
            cancellations.remove(flight, cancelled);
        }
    }
    public void sweep() {
        if (!service.healthy()) {
            return;
        }
        try {
            var candidates = service.sweepJobs();
            for (var hint : candidates) {
                service.sweep(hint);
            }
            if (!service.enabled()) {
                for (var hint : service.dueJobs()) {
                    service.disableQueued(hint);
                }
            }
        } catch (RuntimeException unavailable) {
            service.failed();
            LOG.warn(
                    "Knowledge import AI privacy cleanup unavailable; dispatch stopped; manual import remains independent");
        }
    }
    @Override
    public void close() {
        cancellations.values().forEach(f -> f.set(true));
        dispatch.shutdownNow();
        janitor.shutdownNow();
        if (provider != null) {
            provider.close();
        }
    }
}
