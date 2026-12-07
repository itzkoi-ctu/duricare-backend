package ctu.project.duricare.care.planning.ai.worker;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import ctu.project.duricare.care.planning.ai.service.CareAiProposalService;

/** Dedicated bounded workers; a provider wait never occupies the application's shared scheduler. */
public final class CareAiWorker implements AutoCloseable {
    private final CareAiProposalService service;
    private final ScheduledExecutorService dispatch = executor("care-ai-dispatch");
    private final ScheduledExecutorService janitor = executor("care-ai-privacy");
    private volatile String state = "IDLE";

    public CareAiWorker(CareAiProposalService service) {
        this.service = service;
    }

    private static ScheduledExecutorService executor(String name) {
        return Executors.newSingleThreadScheduledExecutor(action -> {
            var thread = new Thread(action, name);
            thread.setDaemon(true);
            return thread;
        });
    }

    public void start() {
        dispatch.scheduleWithFixedDelay(this::tick, 2, 2, TimeUnit.SECONDS);
        janitor.scheduleWithFixedDelay(this::maintain, 30, 30, TimeUnit.SECONDS);
    }

    public void tick() {
        try {
            state = "CHECKING";
            service.tick();
            state = "IDLE";
        } catch (RuntimeException unavailable) {
            state = "STORE_OR_GATE_UNAVAILABLE";
        }
    }

    private void maintain() {
        try {
            service.maintain();
        } catch (RuntimeException unavailable) {
            state = "STORE_OR_GATE_UNAVAILABLE";
        }
    }

    public String state() {
        return state;
    }

    @Override
    public void close() {
        dispatch.shutdownNow();
        janitor.shutdownNow();
    }
}
