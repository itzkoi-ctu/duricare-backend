package ctu.project.duricare.telemetry.iotlab.service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import ctu.project.duricare.telemetry.iotlab.dto.IotLabRunTrigger;
import ctu.project.duricare.telemetry.iotlab.worker.IotLabPoller;

public interface IIotLabRunLogService {
    Long begin(Instant startedAt, IotLabRunTrigger trigger);

    void complete(Long id, IotLabPoller.Run run);

    void recordReset(Instant startedAt, Instant completedAt, Long streamId);

    Optional<IotLabPoller.Run> latest();

    List<IotLabPoller.Run> recentRuns();
}
