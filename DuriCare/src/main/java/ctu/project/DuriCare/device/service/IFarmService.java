package ctu.project.DuriCare.device.service;

import java.util.List;

import ctu.project.DuriCare.device.dto.FarmRequest;
import ctu.project.DuriCare.device.dto.FarmResponse;

public interface IFarmService {
    FarmResponse create(FarmRequest request);

    FarmResponse getById(Long id);

    List<FarmResponse> getAll();

    FarmResponse update(Long id, FarmRequest request);

    void delete(Long id);
}
