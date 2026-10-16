package ctu.project.DuriCare.device.iotlab;

import java.util.List;

public interface IIotLabIngestService {
    IotLabIngestService.Result ingest(IotLabStreamMapping mapping, List<IotLabClient.Observation> rows);
}
