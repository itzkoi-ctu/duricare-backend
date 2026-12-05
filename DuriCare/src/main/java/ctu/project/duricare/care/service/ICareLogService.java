package ctu.project.duricare.care.service;

import java.util.List;

import ctu.project.duricare.care.dto.CareLogRequest;
import ctu.project.duricare.care.dto.CareLogResponse;

public interface ICareLogService {
    CareLogResponse create(CareLogRequest request);

    CareLogResponse getById(Long id);

    List<CareLogResponse> getAll(String zoneCode);

    CareLogResponse update(Long id, CareLogRequest request);

    void delete(Long id);
}
