package ctu.project.DuriCare.device.service;

import java.util.List;

import ctu.project.DuriCare.device.dto.CareLogRequest;
import ctu.project.DuriCare.device.dto.CareLogResponse;

public interface ICareLogService {
    CareLogResponse create(CareLogRequest request);

    CareLogResponse getById(Long id);

    List<CareLogResponse> getAll(String zoneCode);

    CareLogResponse update(Long id, CareLogRequest request);

    void delete(Long id);
}
