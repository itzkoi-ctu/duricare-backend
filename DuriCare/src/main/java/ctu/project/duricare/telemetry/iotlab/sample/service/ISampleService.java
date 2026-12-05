package ctu.project.duricare.telemetry.iotlab.sample.service;

import java.util.Map;
import java.util.UUID;

public interface ISampleService {
    record Response(int status, Map<String, Object> body) {
    }
    void authorize();
    Response execute(SampleCodec.Command command);
    Map<String, Object> read(UUID operationId);
}
