package ctu.project.duricare.telemetry.iotlab.service;

import java.util.List;

public interface IIotLabMappingService {
    List<IotLabMappingService.MappingResponse> list();

    IotLabMappingService.MappingResponse put(IotLabMappingService.MappingRequest request);

    void delete(Long id);

    IotLabMappingService.MappingResponse resetProgress(Long id, IotLabMappingService.ResetProgressRequest request);

    List<IotLabMappingService.Validation> validate();
}
