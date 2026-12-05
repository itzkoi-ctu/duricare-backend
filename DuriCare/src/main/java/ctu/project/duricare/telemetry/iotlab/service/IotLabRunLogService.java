package ctu.project.duricare.telemetry.iotlab.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import ctu.project.duricare.telemetry.iotlab.dto.IotLabRunTrigger;
import ctu.project.duricare.telemetry.iotlab.dto.IotLabStats;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabRunLog;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabRunLogRepository;
import ctu.project.duricare.telemetry.iotlab.worker.IotLabPoller;

@Service
@RequiredArgsConstructor
@Slf4j
public class IotLabRunLogService implements IIotLabRunLogService {
    private final IotLabRunLogRepository repository;
    private final ObjectMapper json;
    private final Clock iotLabClock;

    @Override
    public Long begin(Instant startedAt, IotLabRunTrigger trigger) {
        var row = new IotLabRunLog();
        row.setStartedAt(startedAt);
        row.setTrigger(trigger);
        row.setOutcome("RUNNING");
        row.setStatsJson(json.writeValueAsString(new IotLabStats().snapshot()));
        return repository.saveAndFlush(row).getId();
    }

    @Override
    public void complete(Long id, IotLabPoller.Run run) {
        var row = id == null ? new IotLabRunLog() : repository.findById(id).orElseGet(IotLabRunLog::new);
        row.setStartedAt(run.startedAt());
        row.setCompletedAt(run.completedAt());
        row.setTrigger(run.trigger());
        row.setOutcome(run.outcome());
        row.setStatsJson(json.writeValueAsString(run.statistics()));
        repository.saveAndFlush(row);
    }

    @Override
    public void recordReset(Instant startedAt, Instant completedAt, Long streamId) {
        var stats = new IotLabStats();
        stats.stream(streamId.toString());
        complete(null, new IotLabPoller.Run(startedAt, completedAt, "COMPLETED", stats.snapshot(), Map.of(streamId, 0L),
                IotLabRunTrigger.RESET, Math.max(0, Duration.between(startedAt, completedAt).toMillis())));
    }

    @Override
    public Optional<IotLabPoller.Run> latest() {
        return repository.findFirstByOrderByStartedAtDescIdDesc().map(this::dto);
    }

    @Override
    public List<IotLabPoller.Run> recentRuns() {
        return repository.findTop20ByOrderByStartedAtDescIdDesc().stream().map(this::dto).toList();
    }

    @Scheduled(fixedRateString = "${iotlab.run-log-prune-interval-ms:86400000}", initialDelayString = "${iotlab.run-log-prune-initial-delay-ms:60000}")
    @Transactional
    public void prune() {
        int deleted = repository.pruneBefore(iotLabClock.instant().minus(Duration.ofDays(30)));
        log.info("IoT Lab run log cleanup deleted={} retentionDays=30", deleted);
    }

    private IotLabPoller.Run dto(IotLabRunLog row) {
        var stats = json.readValue(row.getStatsJson(), IotLabStats.Snapshot.class);
        var inserted = new LinkedHashMap<Long, Long>();
        stats.perStream().forEach((id, s) -> {
            if (id.matches("[0-9]{1,18}")) {
                inserted.put(Long.valueOf(id), s.inserted());
            }
        });
        return new IotLabPoller.Run(row.getStartedAt(), row.getCompletedAt(), row.getOutcome(), stats,
                Map.copyOf(inserted), row.getTrigger(),
                row.getCompletedAt() == null
                        ? null
                        : Math.max(0, Duration.between(row.getStartedAt(), row.getCompletedAt()).toMillis()));
    }
}
