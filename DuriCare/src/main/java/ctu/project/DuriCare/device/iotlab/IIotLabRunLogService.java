package ctu.project.DuriCare.device.iotlab;

import java.time.Instant;
import java.util.*;

public interface IIotLabRunLogService {
    Long begin(Instant startedAt, IotLabRunTrigger trigger);

    void complete(Long id, IotLabPoller.Run run);

    void recordReset(Instant startedAt, Instant completedAt, Long streamId);

    Optional<IotLabPoller.Run> latest();

    List<IotLabPoller.Run> recentRuns();
}
