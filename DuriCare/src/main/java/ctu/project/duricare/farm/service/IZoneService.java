package ctu.project.duricare.farm.service;

import java.util.List;

import ctu.project.duricare.farm.dto.ZoneRequest;
import ctu.project.duricare.farm.dto.ZoneResponse;

public interface IZoneService {
    ZoneResponse create(ZoneRequest request);

    ZoneResponse getById(Long id);

    ZoneResponse getByCode(String code);

    List<ZoneResponse> getAll();

    ZoneResponse update(Long id, ZoneRequest request);

    void delete(Long id);
}
