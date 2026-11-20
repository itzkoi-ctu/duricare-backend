package ctu.project.DuriCare.device.service;

import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.DuriCare.device.dto.ZoneRequest;
import ctu.project.DuriCare.device.dto.ZoneResponse;
import ctu.project.DuriCare.device.entity.Farm;
import ctu.project.DuriCare.device.entity.Sensor;
import ctu.project.DuriCare.device.entity.Tree;
import ctu.project.DuriCare.device.entity.Zone;
import ctu.project.DuriCare.device.enums.GrowthStage;
import ctu.project.DuriCare.device.enums.SensorType;
import ctu.project.DuriCare.device.exception.ResourceNotFoundException;
import ctu.project.DuriCare.device.repository.FarmRepository;
import ctu.project.DuriCare.device.repository.SensorRepository;
import ctu.project.DuriCare.device.repository.TreeRepository;
import ctu.project.DuriCare.device.repository.ZoneRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class ZoneService implements IZoneService {
    private final ZoneRepository zoneRepository;
    private final FarmRepository farmRepository;
    private final TreeRepository treeRepository;
    private final SensorRepository sensorRepository;
    private final ctu.project.DuriCare.auth.CurrentUserContext currentUser;
    private final ctu.project.DuriCare.device.farmvisual.FarmVisualSettings farmVisual;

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
        return toResponse(zoneRepository.findByCode(code).orElseThrow(() -> new ResourceNotFoundException("Zone not found")));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ZoneResponse> getAll() {
        Long farmId = currentUser.listFarmId();
        return (farmId == null ? zoneRepository.findAll() : zoneRepository.findByFarm_IdOrderByCodeAsc(farmId))
                .stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional
    public ZoneResponse update(Long id, ZoneRequest request) {
        Zone zone = findZone(id);
        if (farmVisual.enabled()) {
            if (!java.util.Objects.equals(zone.getCode(), request.code()))
                throw new ctu.project.DuriCare.device.farmvisual.FarmVisualFailure(409,"FV_ZONE_CODE_CHANGE_REQUIRES_COORDINATION");
            if (zone.getFarm()==null || !java.util.Objects.equals(zone.getFarm().getId(), request.farmId()))
                throw new ctu.project.DuriCare.device.farmvisual.FarmVisualFailure(409,"FV_ZONE_TRANSFER_REQUIRES_COORDINATION");
        }
        Farm farm = findFarm(request.farmId());
        ensureCodeAvailable(request.code(), id);
        applyRequest(zone, request, farm);

        List<Tree> trees = treeRepository.findByZoneId(id);
        if (!trees.isEmpty()) {
            Tree representativeTree = trees.get(0);
            representativeTree.setVariety(request.variety());
            representativeTree.setPlantingDate(request.plantingDate() == null
                    ? representativeTree.getPlantingDate()
                    : request.plantingDate());
            treeRepository.save(representativeTree);
        }
        return toResponse(zoneRepository.save(zone));
    }

    @Override
    @Transactional
    public void delete(Long id) {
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
        sensorRepository.saveAll(List.of(
                createSensor(zone, SensorType.TEMPERATURE, "C"),
                createSensor(zone, SensorType.HUMIDITY, "%"),
                createSensor(zone, SensorType.SOIL_MOISTURE, "%")));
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
        return farmRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Farm not found: " + id));
    }

    private Zone findZone(Long id) {
        return zoneRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Zone not found: " + id));
    }

    private ZoneResponse toResponse(Zone zone) {
        List<Tree> trees = treeRepository.findByZoneId(zone.getId());
        Tree representativeTree = trees.isEmpty() ? null : trees.get(0);
        return new ZoneResponse(
                zone.getId(),
                zone.getFarm() == null ? null : zone.getFarm().getId(),
                zone.getFarm() == null ? null : zone.getFarm().getName(),
                zone.getCode(),
                zone.getName(),
                zone.getArea(),
                zone.getSoilType(),
                representativeTree == null ? null : representativeTree.getId(),
                representativeTree == null ? null : representativeTree.getGrowthStage());
    }
}
