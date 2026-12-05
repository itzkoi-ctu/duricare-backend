package ctu.project.duricare.telemetry.source.service;

import java.util.Map;
import java.util.UUID;

public interface IZoneSourceService {
    record Applied(Map<String, Object> receipt, boolean replayed) {
    }
    Applied command(ZoneSourceCodec.Command command);
    Map<String, Object> operation(UUID operationId);
}
