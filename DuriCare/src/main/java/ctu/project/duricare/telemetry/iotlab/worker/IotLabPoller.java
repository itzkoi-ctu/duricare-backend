package ctu.project.duricare.telemetry.iotlab.worker;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import ctu.project.duricare.telemetry.iotlab.client.IotLabClient;
import ctu.project.duricare.telemetry.iotlab.client.ObservationResultParser;
import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;
import ctu.project.duricare.telemetry.iotlab.dto.IotLabRunTrigger;
import ctu.project.duricare.telemetry.iotlab.dto.IotLabStats;
import ctu.project.duricare.telemetry.iotlab.dto.IotLabTimeWindow;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabMappingProgress;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabStreamMapping;
import ctu.project.duricare.telemetry.iotlab.exception.IotLabException;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabMappingProgressRepository;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabStreamMappingRepository;
import ctu.project.duricare.telemetry.iotlab.service.IIotLabAlertService;
import ctu.project.duricare.telemetry.iotlab.service.IIotLabIngestService;
import ctu.project.duricare.telemetry.iotlab.service.IIotLabRunLogService;
import ctu.project.duricare.telemetry.iotlab.service.IotLabExecutionGate;

@Service
@Slf4j
public class IotLabPoller {
    private final IotLabProperties properties;
    private final IotLabClient client;
    private final IIotLabIngestService ingest;
    private final IotLabStreamMappingRepository mappings;
    private final IotLabMappingProgressRepository progress;
    private final IotLabExecutionGate gate;
    private final Clock clock;
    private final IIotLabRunLogService runLog;
    private final IIotLabAlertService alertEvaluation;
    private volatile boolean running;
    private long groupRotation;

    public record Run(Instant startedAt, Instant completedAt, String outcome, IotLabStats.Snapshot statistics,
            Map<Long, Long> insertedPerStream, IotLabRunTrigger trigger, Long durationMs) {
    }

    private volatile Run last = new Run(null, null, "NEVER_RUN", new IotLabStats().snapshot(), Map.of(), null, null);

    private record Retrieved(List<IotLabClient.Observation> rows, boolean complete, String error, Long count,
            Instant min, Instant max) {
    }

    public IotLabPoller(IotLabProperties properties, IotLabClient client, IIotLabIngestService ingest,
            IotLabStreamMappingRepository mappings, IotLabExecutionGate gate, @Qualifier("iotLabClock") Clock clock,
            IotLabMappingProgressRepository progress, IIotLabRunLogService runLog,
            IIotLabAlertService alertEvaluation) {
        this.properties = properties;
        this.client = client;
        this.ingest = ingest;
        this.mappings = mappings;
        this.gate = gate;
        this.clock = clock;
        this.progress = progress;
        this.runLog = runLog;
        this.alertEvaluation = alertEvaluation;
    }

    public Run lastRun() {
        return running ? last : runLog.latest().orElse(last);
    }

    public boolean isRunning() {
        return running;
    }

    @Scheduled(fixedDelayString = "${iotlab.poll-interval-ms:300000}", initialDelayString = "${iotlab.poll-interval-ms:300000}")
    public void scheduledSync() {
        if (!properties.isEnabled()) {
            return;
        }
        try {
            synchronize(null, IotLabRunTrigger.SCHEDULED);
        } catch (RuntimeException ignored) {
            log.warn("IoT Lab scheduled synchronization failed safely");
        }
    }

    /**
     * Synchronous; days=1..30. Pending windows resume before a new manual range may start.
     */
    public Run synchronize(Integer days) {
        return synchronize(days, IotLabRunTrigger.MANUAL);
    }

    private Run synchronize(Integer days, IotLabRunTrigger trigger) {
        if (days != null && (days < 1 || days > 30)) {
            throw new IotLabException("BACKFILL_DAYS_INVALID");
        }
        if (!properties.isEnabled()) {
            return new Run(null, null, "DISABLED", new IotLabStats().snapshot(), Map.of(), trigger, 0L);
        }
        if (!gate.enter()) {
            return new Run(null, null, "BUSY", new IotLabStats().snapshot(), Map.of(), trigger, 0L);
        }
        running = true;
        Instant start = clock.instant();
        IotLabStats stats = new IotLabStats();
        Map<Long, Long> inserted = new LinkedHashMap<>();
        last = new Run(start, null, "RUNNING", stats.snapshot(), Map.of(), trigger, null);
        Long logId = null;
        try {
            logId = runLog.begin(start, trigger);
        } catch (RuntimeException failure) {
            log.warn("IoT Lab run log start persistence failed");
        }
        boolean incomplete = false;
        try {
            properties.validateForUse();
            List<Map.Entry<IotLabTimeWindow, List<IotLabStreamMapping>>> groups = new ArrayList<>();
            var enabled = mappings.findByEnabledTrueOrderByStreamIdAsc();
            Map<Long, IotLabMappingProgress> states = new HashMap<>();
            progress.findAllById(enabled.stream().map(IotLabStreamMapping::getId).toList())
                    .forEach(s -> states.put(s.getMappingId(), s));
            for (var mapping : enabled) {
                var state = states.computeIfAbsent(mapping.getId(), IotLabMappingProgress::fresh);
                stats.stream(mapping.getStreamId().toString());
                inserted.put(mapping.getStreamId(), 0L);
                if (state.getBlockedSince() != null) {
                    incomplete = true;
                    continue;
                }
                try {
                    if (mapping.getPendingFrom() == null) {
                        Instant from = state.getRestartFrom() != null
                                ? state.getRestartFrom()
                                : days != null
                                        ? start.minus(Duration.ofDays(days))
                                        : mapping.getLastResultTime() == null
                                                ? start.minus(Duration.ofDays(properties.getBackfillDays()))
                                                : mapping.getLastResultTime()
                                                        .minus(Duration.ofMinutes(properties.getOverlapMinutes()));
                        if (from.isAfter(start)) {
                            throw new IotLabException("CHECKPOINT_IN_FUTURE");
                        }
                        mapping.setPendingFrom(IotLabTimeWindow.floor(from));
                        mapping.setPendingTo(IotLabTimeWindow.ceil(start));
                        mapping.setPendingEnd(IotLabTimeWindow.ceil(start));
                    }
                    // Normalize old durable windows too, so validation and sent bounds are identical.
                    var window = new IotLabTimeWindow(mapping.getPendingFrom(), mapping.getPendingEnd());
                    mapping.setPendingFrom(window.from());
                    mapping.setPendingEnd(window.to());
                    mapping.setPendingTo(IotLabTimeWindow.ceil(mapping.getPendingTo()));
                    mapping = mappings.saveAndFlush(mapping);
                    if (state.getRestartFrom() != null) {
                        state.setRestartFrom(null);
                        states.put(mapping.getId(), progress.saveAndFlush(state));
                    }
                    // Live multi-stream byRange synthesizes null-result rows at other streams' times.
                    // Fetch individually so each stream's fetched count equals its own platform count.
                    groups.add(Map.entry(window, List.of(mapping)));
                } catch (RuntimeException failure) {
                    stats.incrementErrors();
                    incomplete = true;
                }
            }
            var orderedGroups = new ArrayList<>(groups);
            if (!orderedGroups.isEmpty()) {
                Collections.rotate(orderedGroups, -Math.floorMod(groupRotation, orderedGroups.size()));
                groupRotation += Math.max(1, Math.min(orderedGroups.size(), properties.getMaxPagesPerRun()));
            }
            for (int groupIndex = 0; groupIndex < orderedGroups.size(); groupIndex++) {
                var entry = orderedGroups.get(groupIndex);
                IotLabTimeWindow window = entry.getKey();
                var group = entry.getValue();
                Retrieved retrieved;
                int remaining = properties.getMaxPagesPerRun() - (int) stats.pages();
                int allowance = remaining == 0 ? 0 : Math.max(1, remaining / (orderedGroups.size() - groupIndex));
                try {
                    retrieved = allowance == 0
                            ? new Retrieved(List.of(), false, "PAGE_BUDGET_WAITING", null, null, null)
                            : retrieve(group.stream().map(IotLabStreamMapping::getStreamId).toList(), window, stats,
                                    allowance);
                } catch (RuntimeException failure) {
                    stats.incrementErrors();
                    retrieved = new Retrieved(List.of(), false, IotLabException.safeError(failure), null, null, null);
                }
                Set<String> streamIds = new HashSet<>();
                group.forEach(m -> streamIds.add(m.getStreamId().toString()));
                retrieved.rows().stream().filter(r -> !streamIds.contains(r.dataStreamId())).forEach(r -> {
                    stats.incrementSkippedUnmapped();
                    stats.stream(r.dataStreamId()).incrementSkippedUnmapped();
                });
                for (var mapping : group) {
                    var state = states.get(mapping.getId());
                    try {
                        var streamRows = retrieved.rows().stream()
                                .filter(r -> mapping.getStreamId().toString().equals(r.dataStreamId())).toList();
                        var result = ingest.ingest(mapping, streamRows);
                        stats.add(mapping.getStreamId(), result.stats());
                        inserted.put(mapping.getStreamId(), result.stats().inserted());
                        observeCadence(state, streamRows);
                        boolean emptyWarning = false;
                        boolean cadenceUnknown = false;
                        if (retrieved.complete() && streamRows.isEmpty()) {
                            state.setEmptyRuns(state.getEmptyRuns() + 1);
                            cadenceUnknown = state.getObservedCadenceMillis() == null;
                            emptyWarning = !cadenceUnknown && Duration.between(window.from(), window.to()).toMillis()
                                    / 3.0 > state.getObservedCadenceMillis();
                            if (emptyWarning || cadenceUnknown) {
                                log.warn(
                                        "IoT Lab empty window mappingId={} streamId={} startTime={} endTime={} count={} observedCadenceMillis={}",
                                        mapping.getId(), mapping.getStreamId(), IotLabTimeWindow.format(window.from()),
                                        IotLabTimeWindow.format(window.to()), retrieved.count(),
                                        state.getObservedCadenceMillis());
                            }
                        }
                        if (retrieved.complete() && result.stats().errors() == 0 && !emptyWarning) {
                            state.clearFailure();
                            if (result.maxResultTime() != null && (mapping.getLastResultTime() == null
                                    || result.maxResultTime().isAfter(mapping.getLastResultTime()))) {
                                mapping.setLastResultTime(result.maxResultTime());
                            }
                            if (window.to().equals(mapping.getPendingTo())) {
                                mapping.setPendingFrom(null);
                                mapping.setPendingTo(null);
                                mapping.setPendingEnd(null);
                                if (!cadenceUnknown) {
                                    mapping.setLastSuccessAt(clock.instant());
                                }
                                mapping.setLastError(cadenceUnknown ? "EMPTY_WINDOW_CADENCE_UNKNOWN" : null);
                                if (cadenceUnknown) {
                                    state.setErrorFrom(window.from());
                                    state.setErrorTo(window.to());
                                    state.setErrorCount(retrieved.count());
                                    incomplete = true;
                                }
                            } else {
                                // Inclusive replay at the exact boundary preserves all identical timestamps.
                                mapping.setPendingFrom(window.to());
                                mapping.setPendingEnd(mapping.getPendingTo());
                                mapping.setLastError("BACKFILL_INCOMPLETE");
                                incomplete = true;
                            }
                        } else {
                            incomplete = true;
                            mapping.setLastError(result.stats().errors() > 0
                                    ? "PERSISTENCE_PARTIAL_FAILURE"
                                    : emptyWarning ? "EMPTY_WINDOW" : retrieved.error());
                            if (!"PAGE_BUDGET_WAITING".equals(mapping.getLastError())) {
                                state.fail(mapping.getLastError(), window, retrieved.min(), retrieved.max(),
                                        retrieved.count(), clock.instant());
                            }
                            if (result.stats().errors() == 0 && "PAGINATION_INCOMPLETE".equals(retrieved.error())) {
                                Duration span = Duration.between(window.from(), window.to());
                                Instant midpoint = window.from().plus(span.dividedBy(2)).truncatedTo(ChronoUnit.MILLIS);
                                if (midpoint.isAfter(window.from()) && midpoint.isBefore(window.to())) {
                                    mapping.setPendingEnd(midpoint);
                                } else {
                                    mapping.setLastError("DENSE_TIMESTAMP_REQUIRES_HIGHER_PAGE_LIMIT");
                                }
                            }
                        }
                        mappings.saveAndFlush(mapping);
                        progress.saveAndFlush(state);
                        if (mapping.getPendingFrom() == null && mapping.getLastError() == null) {
                            try {
                                alertEvaluation.evaluate(mapping, result.newestSavedExternalId());
                            } catch (RuntimeException failure) {
                                stats.incrementErrors();
                                log.warn("IoT Lab alert decision mappingId={} streamId={} decision=failed",
                                        mapping.getId(), mapping.getStreamId());
                            }
                        }
                    } catch (RuntimeException failure) {
                        stats.incrementErrors();
                        incomplete = true;
                        try {
                            mapping.setLastError(IotLabException.safeError(failure));
                            state.fail(mapping.getLastError(), window, retrieved.min(), retrieved.max(),
                                    retrieved.count(), clock.instant());
                            mappings.saveAndFlush(mapping);
                            progress.saveAndFlush(state);
                        } catch (RuntimeException ignored) {
                            /* Durable previous window remains the recovery point. */ }
                    }
                }
            }
        } catch (RuntimeException failure) {
            stats.incrementErrors();
            incomplete = true;
        } finally {
            String outcome = stats.errors() > 0
                    ? (stats.inserted() > 0 ? "PARTIAL" : "FAILED")
                    : incomplete ? "INCOMPLETE" : "COMPLETED";
            Instant completed = clock.instant();
            last = new Run(start, completed, outcome, stats.snapshot(), Map.copyOf(inserted), trigger,
                    Math.max(0, Duration.between(start, completed).toMillis()));
            try {
                runLog.complete(logId, last);
            } catch (RuntimeException failure) {
                log.warn("IoT Lab run log completion persistence failed");
            } finally {
                log.info("IoT Lab synchronization trigger={} outcome={} durationMs={} statistics={}", trigger, outcome,
                        last.durationMs(), stats.snapshot());
                running = false;
                gate.leave();
            }
        }
        return last;
    }

    private Retrieved retrieve(List<Long> streams, IotLabTimeWindow window, IotLabStats stats, int allowance) {
        List<IotLabClient.Observation> rows = new ArrayList<>();
        Set<Object> seen = new HashSet<>();
        int offset = 0;
        Long declared = null;
        Instant min = null, max = null;
        for (int attempt = 0; attempt < allowance; attempt++) {
            IotLabClient.Page page;
            stats.incrementPages();
            long fetchStarted = System.nanoTime();
            try {
                page = client.fetchObservations(streams, window.from(), window.to(), properties.getPageSize(), offset);
            } catch (RuntimeException failure) {
                stats.incrementErrors();
                return new Retrieved(rows, false, IotLabException.safeError(failure), declared, min, max);
            } finally {
                stats.addFetchNanos(System.nanoTime() - fetchStarted);
            }
            stats.addFetched(page.rows().size());
            boolean outside = false;
            for (var row : page.rows()) {
                stats.stream(row.dataStreamId()).incrementFetched();
                try {
                    Instant time = ObservationResultParser.timestamp(row.resultTime());
                    min = min == null || time.isBefore(min) ? time : min;
                    max = max == null || time.isAfter(max) ? time : max;
                    outside |= !window.contains(time);
                } catch (IotLabException malformed) {
                    /* Ingest classifies malformed timestamps. */ }
            }
            if (outside || declared != null && declared != page.count()) {
                for (var row : page.rows()) {
                    stats.incrementSkippedResponse();
                    stats.stream(row.dataStreamId()).incrementSkippedResponse();
                }
                return new Retrieved(rows, false, outside ? "RESPONSE_OUTSIDE_WINDOW" : "PAGINATION_INCOMPLETE",
                        page.count(), min, max);
            }
            declared = page.count();
            int fresh = 0;
            for (var row : page.rows()) {
                Object key = row.id() == null ? row : row.id();
                if (seen.add(key)) {
                    rows.add(row);
                    fresh++;
                } else {
                    stats.incrementDuplicates();
                    stats.stream(row.dataStreamId()).incrementDuplicates();
                }
            }
            offset += page.rows().size();
            boolean end = page.rows().size() < properties.getPageSize() || offset >= page.count();
            if (end) {
                return new Retrieved(rows, seen.size() == page.count(),
                        seen.size() == page.count() ? null : "PAGINATION_INCOMPLETE", declared, min, max);
            }
            if (fresh == 0) {
                return new Retrieved(rows, false, "PAGINATION_INCOMPLETE", declared, min, max);
            }
        }
        return new Retrieved(rows, false, "PAGINATION_INCOMPLETE", declared, min, max);
    }

    private static void observeCadence(IotLabMappingProgress state, List<IotLabClient.Observation> rows) {
        var times = new TreeSet<Instant>();
        for (var row : rows) {
            try {
                times.add(ObservationResultParser.timestamp(row.resultTime()));
            } catch (IotLabException ignored) {
            }
        }
        var gaps = new ArrayList<Long>();
        Instant previous = null;
        for (Instant time : times) {
            if (previous != null) {
                gaps.add(Duration.between(previous, time).toMillis());
            }
            previous = time;
        }
        gaps.removeIf(gap -> gap <= 0);
        if (!gaps.isEmpty()) {
            Collections.sort(gaps);
            state.setObservedCadenceMillis(gaps.get(gaps.size() / 2));
        }
    }

}
