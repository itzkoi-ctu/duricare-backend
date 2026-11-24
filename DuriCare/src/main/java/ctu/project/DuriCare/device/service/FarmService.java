package ctu.project.DuriCare.device.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.DuriCare.device.dto.FarmRequest;
import ctu.project.DuriCare.device.dto.FarmResponse;
import ctu.project.DuriCare.device.entity.Farm;
import ctu.project.DuriCare.device.exception.ResourceNotFoundException;
import ctu.project.DuriCare.device.repository.FarmRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class FarmService implements IFarmService {
    private final FarmRepository farmRepository;

    @Override
    @Transactional
    public FarmResponse create(FarmRequest request) {
        request = ctu.project.DuriCare.device.setup.FarmSetupRules.normalize(request);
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
        request = ctu.project.DuriCare.device.setup.FarmSetupRules.normalize(request);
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
        ctu.project.DuriCare.device.setup.FarmSetupRules.positiveId(id);
        return farmRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Farm not found: " + id));
    }

    private FarmResponse toResponse(Farm farm) {
        List<Long> zoneIds = farm.getZones() == null
                ? List.of()
                : farm.getZones().stream().map(zone -> zone.getId()).toList();
        return new FarmResponse(farm.getId(), farm.getName(), farm.getLocation(), farm.getArea(), zoneIds, farm.getLatitude(), farm.getLongitude());
    }
}
