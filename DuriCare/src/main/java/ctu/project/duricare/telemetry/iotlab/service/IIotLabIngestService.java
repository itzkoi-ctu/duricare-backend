package ctu.project.duricare.telemetry.iotlab.service;

import java.util.List;

import ctu.project.duricare.telemetry.iotlab.client.IotLabClient;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabStreamMapping;

public interface IIotLabIngestService {
    IotLabIngestService.Result ingest(IotLabStreamMapping mapping, List<IotLabClient.Observation> rows);
}
