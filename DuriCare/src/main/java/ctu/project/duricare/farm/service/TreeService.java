package ctu.project.duricare.farm.service;

import java.time.LocalDate;
import java.util.List;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.duricare.care.planning.service.CareMutationCoordinator;
import ctu.project.duricare.farm.dto.TreeRequest;
import ctu.project.duricare.farm.dto.TreeResponse;
import ctu.project.duricare.farm.dto.UpdateGrowthStageRequest;
import ctu.project.duricare.farm.entity.Tree;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.farm.repository.TreeRepository;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;

@Service
@RequiredArgsConstructor
@Slf4j
public class TreeService implements ITreeService {
    private final TreeRepository treeRepository;
    private final ZoneRepository zoneRepository;
    private final CurrentUserContext currentUser;

    // Optional injection preserves existing isolated legacy constructors/tests; the runtime bean is supplied.
    private CareMutationCoordinator carePlanning;

    @Autowired(required = false)
    public void carePlanning(CareMutationCoordinator coordinator) {
        this.carePlanning = coordinator;
    }

    @Override
    @Transactional
    public TreeResponse create(TreeRequest request) {
        if (carePlanning != null) {
            carePlanning.tree(null, request.zoneId());
        }
        Tree tree = new Tree();
        tree.setZone(findZone(request.zoneId()));
        tree.setVariety(request.variety());
        tree.setPlantingDate(request.plantingDate() == null ? LocalDate.now() : request.plantingDate());
        tree.setGrowthStage(GrowthStage.KIEN_THIET_CO_BAN);
        return toResponse(treeRepository.save(tree));
    }

    @Override
    @Transactional(readOnly = true)
    public TreeResponse getById(Long id) {
        return toResponse(findTree(id));
    }

    @Override
    @Transactional(readOnly = true)
    public List<TreeResponse> getAll() {
        return treeRepository.findAll().stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional
    public TreeResponse update(Long id, TreeRequest request) {
        if (carePlanning != null) {
            carePlanning.tree(id, request.zoneId());
        }
        Tree tree = findTree(id);
        if (request.zoneId() != null) {
            tree.setZone(findZone(request.zoneId()));
        }
        tree.setVariety(request.variety());
        tree.setPlantingDate(request.plantingDate());
        return toResponse(treeRepository.save(tree));
    }

    @Override
    @Transactional
    public TreeResponse updateGrowthStage(Long treeId, UpdateGrowthStageRequest request) {
        if (carePlanning != null) {
            carePlanning.tree(treeId, null);
        }
        Tree tree = findTree(treeId);
        currentUser.assertZoneAccess(tree.getZone().getCode());
        tree.setGrowthStage(request.growthStage());
        return toResponse(treeRepository.save(tree));
    }

    @Override
    @Transactional
    public void delete(Long id) {
        if (carePlanning != null) {
            carePlanning.tree(id, null);
        }
        treeRepository.delete(findTree(id));
    }

    private Tree findTree(Long id) {
        return treeRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Tree not found: " + id));
    }

    private Zone findZone(Long id) {
        return zoneRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Zone not found: " + id));
    }

    private TreeResponse toResponse(Tree tree) {
        return new TreeResponse(tree.getId(), tree.getZone() == null ? null : tree.getZone().getId(),
                tree.getZone() == null ? null : tree.getZone().getCode(), tree.getVariety(), tree.getPlantingDate(),
                tree.getGrowthStage());
    }
}
