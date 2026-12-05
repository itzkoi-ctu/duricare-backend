package ctu.project.duricare.farm.service;

import java.util.List;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.duricare.farm.dto.FarmRequest;
import ctu.project.duricare.farm.dto.FarmResponse;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.repository.FarmRepository;
import ctu.project.duricare.farm.setup.service.FarmSetupRules;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;

@Service
@RequiredArgsConstructor
@Slf4j
public class FarmService implements IFarmService {
    private final FarmRepository farmRepository;

    @Override
    @Transactional
    public FarmResponse create(FarmRequest request) {
        request = FarmSetupRules.normalize(request);
        Farm farm = new Farm();
        farm.setName(request.name());
        farm.setLocation(request.location());
        farm.setArea(request.area());
        farm.setLatitude(request.latitude());
        farm.setLongitude(request.longitude());
        return toResponse(farmRepository.save(farm));
    }

    @Override
    @Transactional(readOnly = true)
    public FarmResponse getById(Long id) {
        return toResponse(findFarm(id));
    }

    @Override
    @Transactional(readOnly = true)
    public List<FarmResponse> getAll() {
        return farmRepository.findAll().stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional
    public FarmResponse update(Long id, FarmRequest request) {
        request = FarmSetupRules.normalize(request);
        Farm farm = findFarm(id);
        farm.setName(request.name());
        farm.setLocation(request.location());
        farm.setArea(request.area());
        farm.setLatitude(request.latitude());
        farm.setLongitude(request.longitude());
        return toResponse(farmRepository.save(farm));
    }

    @Override
    @Transactional
    public void delete(Long id) {
        farmRepository.delete(findFarm(id));
    }

    private Farm findFarm(Long id) {
        FarmSetupRules.positiveId(id);
        return farmRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Farm not found: " + id));
    }

    private FarmResponse toResponse(Farm farm) {
        List<Long> zoneIds = farm.getZones() == null
                ? List.of()
                : farm.getZones().stream().map(zone -> zone.getId()).toList();
        return new FarmResponse(farm.getId(), farm.getName(), farm.getLocation(), farm.getArea(), zoneIds,
                farm.getLatitude(), farm.getLongitude());
    }
}
