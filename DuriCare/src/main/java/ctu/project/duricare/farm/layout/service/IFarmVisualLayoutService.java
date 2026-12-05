package ctu.project.duricare.farm.layout.service;

import java.util.UUID;

import ctu.project.duricare.farm.layout.dto.FarmVisualDtos;

public interface IFarmVisualLayoutService {
    void authorizeRead(long farmId);
    void authorizeWrite(long farmId);
    FarmVisualDtos.Layout read(long farmId);
    FarmVisualDtos.Receipt save(long farmId, FarmVisualLayoutRules.Save request);
    FarmVisualDtos.Receipt operation(long farmId, UUID operationId);
}
