package ctu.project.duricare.farm.service;

import java.util.List;

import ctu.project.duricare.farm.dto.FarmRequest;
import ctu.project.duricare.farm.dto.FarmResponse;

public interface IFarmService {
    FarmResponse create(FarmRequest request);

    FarmResponse getById(Long id);

    List<FarmResponse> getAll();

    FarmResponse update(Long id, FarmRequest request);

    void delete(Long id);
}
