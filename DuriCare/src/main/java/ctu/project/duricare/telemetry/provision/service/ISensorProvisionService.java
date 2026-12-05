package ctu.project.duricare.telemetry.provision.service;

import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.provision.dto.SensorProvisionRequest;

public interface ISensorProvisionService {
    record Result(long id, String zoneCode, SensorType type, String unit, boolean created) { }
    Result provision(String zone, SensorType type, SensorProvisionRequest request);
}
