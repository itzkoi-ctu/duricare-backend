package ctu.project.duricare.telemetry.service;

import ctu.project.duricare.telemetry.dto.SensorRequest;
import ctu.project.duricare.telemetry.dto.SensorType;

public interface ISensorIngestService {
    void process(SensorRequest payload);

    default void process(SensorRequest payload, String topic) {
        process(payload);
    }
}
