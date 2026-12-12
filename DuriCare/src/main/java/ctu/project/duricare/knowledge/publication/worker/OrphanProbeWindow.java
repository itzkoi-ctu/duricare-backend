package ctu.project.duricare.knowledge.publication.worker;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

import ctu.project.duricare.knowledge.publication.dto.PublicationWork.OrphanNamespace;

/** Per-process bounded scheduling only. Restart permits a fresh probe, never a cleanup receipt. */
final class OrphanProbeWindow {
    private static final int CAPACITY = 4096;
    private static final long INTERVAL = TimeUnit.HOURS.toNanos(1);
    private final LongSupplier nanos;
    private final Map<UUID, Long> attempts = new HashMap<>();
    private final Map<UUID, UUID> runs = new LinkedHashMap<>();
    private UUID cursor;

    OrphanProbeWindow(LongSupplier nanos) {
        this.nanos = nanos;
    }

    Set<UUID> recent() {
        long now = nanos.getAsLong();
        attempts.entrySet().removeIf(e -> now - e.getValue() >= INTERVAL);
        return Set.copyOf(attempts.keySet());
    }

    int remaining() {
        return CAPACITY - attempts.size();
    }

    Map<UUID, UUID> runCursors() {
        return Map.copyOf(runs);
    }

    UUID cursor() {
        return cursor;
    }

    void rewind() {
        cursor = null;
    }

    void attempted(OrphanNamespace hint) {
        if (attempts.size() >= CAPACITY && !attempts.containsKey(hint.runId())) {
            throw new IllegalStateException("Orphan probe window full");
        }
        attempts.put(hint.runId(), nanos.getAsLong());
        runs.remove(hint.publicationId());
        runs.put(hint.publicationId(), hint.runId());
        if (runs.size() > CAPACITY) {
            runs.remove(runs.keySet().iterator().next());
        }
        cursor = hint.publicationId();
    }
}
