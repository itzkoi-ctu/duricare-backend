package ctu.project.duricare.telemetry.iotlab.service;

import ctu.project.duricare.telemetry.iotlab.entity.IotLabStreamMapping;

public interface IIotLabAlertService {
    void evaluate(IotLabStreamMapping mapping, String newestSavedExternalId);
}
