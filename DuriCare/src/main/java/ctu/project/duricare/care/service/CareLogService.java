package ctu.project.duricare.care.service;

import java.time.Instant;
import java.util.List;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import ctu.project.duricare.care.planning.service.CareMutationCoordinator;
import ctu.project.duricare.care.dto.CareLogRequest;
import ctu.project.duricare.care.dto.CareLogResponse;
import ctu.project.duricare.care.entity.CareLog;
import ctu.project.duricare.care.repository.CareLogRepository;
import ctu.project.duricare.farm.entity.Tree;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.repository.TreeRepository;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;

@Service
@RequiredArgsConstructor
@Slf4j
public class CareLogService implements ICareLogService {
    private final CareLogRepository careLogRepository;
    private final ZoneRepository zoneRepository;
    private final TreeRepository treeRepository;
    private final CurrentUserContext currentUser;

    // Optional injection preserves existing isolated legacy constructors/tests; the runtime bean is supplied.
    private CareMutationCoordinator carePlanning;

    @Autowired(required = false)
    public void carePlanning(CareMutationCoordinator coordinator) {
        this.carePlanning = coordinator;
    }

    @Override
    @Transactional
    public CareLogResponse create(CareLogRequest request) {
        if (carePlanning != null) {
            carePlanning.careLog(null, request.zoneId());
        }
        CareLog careLog = new CareLog();
        applyRequest(careLog, request);
        return toResponse(careLogRepository.save(careLog));
    }

    @Override
    @Transactional(readOnly = true)
    public CareLogResponse getById(Long id) {
        return toResponse(findCareLog(id));
    }

    @Override
    @Transactional(readOnly = true)
    public List<CareLogResponse> getAll(String zoneCode) {
        if (zoneCode != null) {
            currentUser.assertZoneAccess(zoneCode);
            Zone zone = zoneRepository.findByCode(zoneCode)
                    .orElseThrow(() -> new ResourceNotFoundException("Zone not found"));
            return careLogRepository.findByZoneIdOrderByPerformedAtDesc(zone.getId()).stream().map(this::toResponse)
                    .toList();
        }
        Long farmId = currentUser.listFarmId();
        return (farmId == null
                ? careLogRepository.findAll()
                : careLogRepository.findByZone_Farm_IdOrderByPerformedAtDesc(farmId)).stream().map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional
    public CareLogResponse update(Long id, CareLogRequest request) {
        if (carePlanning != null) {
            carePlanning.careLog(id, request.zoneId());
        }
        CareLog careLog = findCareLog(id);
        applyRequest(careLog, request);
        return toResponse(careLogRepository.save(careLog));
    }

    @Override
    @Transactional
    public void delete(Long id) {
        if (carePlanning != null) {
            carePlanning.careLog(id, null);
        }
        careLogRepository.delete(findCareLog(id));
    }

    private void applyRequest(CareLog careLog, CareLogRequest request) {
        currentUser.assertZoneIdAccess(request.zoneId());
        Zone zone = zoneRepository.findById(request.zoneId())
                .orElseThrow(() -> new ResourceNotFoundException("Zone not found: " + request.zoneId()));
        Tree tree = request.treeId() == null
                ? null
                : treeRepository.findById(request.treeId())
                        .orElseThrow(() -> new ResourceNotFoundException("Tree not found: " + request.treeId()));
        if (tree != null) {
            currentUser.assertZoneAccess(tree.getZone().getCode());
            if (!zone.getId().equals(tree.getZone().getId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Care log tree must belong to the requested zone");
            }
        }

        careLog.setZone(zone);
        careLog.setTree(tree);
        careLog.setActionType(request.actionType());
        careLog.setNote(request.note());
        careLog.setPerformBy(request.performBy());
        careLog.setPerformedAt(request.performedAt() == null ? Instant.now() : request.performedAt());
    }

    private CareLog findCareLog(Long id) {
        CareLog log = careLogRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Care log not found: " + id));
        currentUser.assertZoneAccess(log.getZone().getCode());
        return log;
    }

    private CareLogResponse toResponse(CareLog careLog) {
        return new CareLogResponse(careLog.getId(), careLog.getZone() == null ? null : careLog.getZone().getId(),
                careLog.getZone() == null ? null : careLog.getZone().getCode(),
                careLog.getTree() == null ? null : careLog.getTree().getId(), careLog.getActionType(),
                careLog.getNote(), careLog.getPerformBy(), careLog.getPerformedAt());
    }
}
