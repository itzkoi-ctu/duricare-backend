package ctu.project.duricare.farm.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.duricare.care.planning.service.CareMutationCoordinator;
import ctu.project.duricare.farm.dto.ZoneRequest;
import ctu.project.duricare.farm.dto.ZoneResponse;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.entity.Tree;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.farm.layout.config.FarmVisualSettings;
import ctu.project.duricare.farm.layout.exception.FarmVisualFailure;
import ctu.project.duricare.farm.repository.FarmRepository;
import ctu.project.duricare.farm.repository.TreeRepository;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.repository.SensorRepository;

@Service
@RequiredArgsConstructor
@Slf4j
public class ZoneService implements IZoneService {
    private final ZoneRepository zoneRepository;
    private final FarmRepository farmRepository;
    private final TreeRepository treeRepository;
    private final SensorRepository sensorRepository;
    private final CurrentUserContext currentUser;
    private final FarmVisualSettings farmVisual;

    // Optional injection preserves existing isolated legacy constructors/tests; the runtime bean is supplied.
    private CareMutationCoordinator carePlanning;

    @Autowired(required = false)
    public void carePlanning(CareMutationCoordinator coordinator) {
        this.carePlanning = coordinator;
    }

    @Override
    @Transactional
    public ZoneResponse create(ZoneRequest request) {
        Farm farm = findFarm(request.farmId());
        ensureCodeAvailable(request.code(), null);

        Zone zone = new Zone();
        applyRequest(zone, request, farm);
        Zone savedZone = zoneRepository.save(zone);

        Tree representativeTree = new Tree();
        representativeTree.setZone(savedZone);
        representativeTree.setVariety(request.variety());
        representativeTree.setPlantingDate(request.plantingDate() == null ? LocalDate.now() : request.plantingDate());
        representativeTree.setGrowthStage(GrowthStage.KIEN_THIET_CO_BAN);
        treeRepository.save(representativeTree);

        createDefaultSensors(savedZone);

        return toResponse(savedZone);
    }

    @Override
    @Transactional(readOnly = true)
    public ZoneResponse getById(Long id) {
        Zone zone = findZone(id);
        currentUser.assertFarmAccess(zone.getFarm() == null ? null : zone.getFarm().getId());
        return toResponse(zone);
    }

    @Override
    @Transactional(readOnly = true)
    public ZoneResponse getByCode(String code) {
        currentUser.assertZoneAccess(code);
        return toResponse(
                zoneRepository.findByCode(code).orElseThrow(() -> new ResourceNotFoundException("Zone not found")));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ZoneResponse> getAll() {
        Long farmId = currentUser.listFarmId();
        return (farmId == null ? zoneRepository.findAll() : zoneRepository.findByFarm_IdOrderByCodeAsc(farmId)).stream()
                .map(this::toResponse).toList();
    }

    @Override
    @Transactional
    public ZoneResponse update(Long id, ZoneRequest request) {
        if (carePlanning != null) {
            carePlanning.zone(id);
        }
        Zone zone = findZone(id);
        if (farmVisual.enabled()) {
            if (!Objects.equals(zone.getCode(), request.code())) {
                throw new FarmVisualFailure(409, "FV_ZONE_CODE_CHANGE_REQUIRES_COORDINATION");
            }
            if (zone.getFarm() == null || !Objects.equals(zone.getFarm().getId(), request.farmId())) {
                throw new FarmVisualFailure(409, "FV_ZONE_TRANSFER_REQUIRES_COORDINATION");
            }
        }
        Farm farm = findFarm(request.farmId());
        ensureCodeAvailable(request.code(), id);
        applyRequest(zone, request, farm);

        List<Tree> trees = treeRepository.findByZoneId(id);
        if (!trees.isEmpty()) {
            Tree representativeTree = trees.get(0);
            representativeTree.setVariety(request.variety());
            representativeTree.setPlantingDate(
                    request.plantingDate() == null ? representativeTree.getPlantingDate() : request.plantingDate());
            treeRepository.save(representativeTree);
        }
        return toResponse(zoneRepository.save(zone));
    }

    @Override
    @Transactional
    public void delete(Long id) {
        if (carePlanning != null) {
            carePlanning.zone(id);
        }
        zoneRepository.delete(findZone(id));
    }

    private void applyRequest(Zone zone, ZoneRequest request, Farm farm) {
        zone.setFarm(farm);
        zone.setCode(request.code());
        zone.setName(request.name());
        zone.setArea(request.area());
        zone.setSoilType(request.soilType());
    }

    private void createDefaultSensors(Zone zone) {
        sensorRepository.saveAll(List.of(createSensor(zone, SensorType.TEMPERATURE, "C"),
                createSensor(zone, SensorType.HUMIDITY, "%"), createSensor(zone, SensorType.SOIL_MOISTURE, "%")));
    }

    private Sensor createSensor(Zone zone, SensorType type, String unit) {
        Sensor sensor = new Sensor();
        sensor.setZone(zone);
        sensor.setType(type);
        sensor.setUnit(unit);
        return sensor;
    }

    private void ensureCodeAvailable(String code, Long currentId) {
        log.info("Checking if code {} is available", code);
        zoneRepository.findByCode(code).ifPresent(existing -> {
            if (!existing.getId().equals(currentId)) {
                throw new IllegalArgumentException("Zone code is already taken: " + code);
            }
        });
    }

    private Farm findFarm(Long id) {
        return farmRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Farm not found: " + id));
    }

    private Zone findZone(Long id) {
        return zoneRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Zone not found: " + id));
    }

    private ZoneResponse toResponse(Zone zone) {
        List<Tree> trees = treeRepository.findByZoneId(zone.getId());
        Tree representativeTree = trees.isEmpty() ? null : trees.get(0);
        return new ZoneResponse(zone.getId(), zone.getFarm() == null ? null : zone.getFarm().getId(),
                zone.getFarm() == null ? null : zone.getFarm().getName(), zone.getCode(), zone.getName(),
                zone.getArea(), zone.getSoilType(), representativeTree == null ? null : representativeTree.getId(),
                representativeTree == null ? null : representativeTree.getGrowthStage());
    }
}
