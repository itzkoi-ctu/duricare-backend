package ctu.project.DuriCare.device.service;

import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.DuriCare.device.dto.TreeRequest;
import ctu.project.DuriCare.device.dto.TreeResponse;
import ctu.project.DuriCare.device.dto.UpdateGrowthStageRequest;
import ctu.project.DuriCare.device.entity.Tree;
import ctu.project.DuriCare.device.entity.Zone;
import ctu.project.DuriCare.device.enums.GrowthStage;
import ctu.project.DuriCare.device.exception.ResourceNotFoundException;
import ctu.project.DuriCare.device.repository.TreeRepository;
import ctu.project.DuriCare.device.repository.ZoneRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class TreeService implements ITreeService {
    private final TreeRepository treeRepository;
    private final ZoneRepository zoneRepository;
    private final ctu.project.DuriCare.auth.CurrentUserContext currentUser;

    @Override
    @Transactional
    public TreeResponse create(TreeRequest request) {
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
        Tree tree = findTree(treeId);
        currentUser.assertZoneAccess(tree.getZone().getCode());
        tree.setGrowthStage(request.growthStage());
        return toResponse(treeRepository.save(tree));
    }

    @Override
    @Transactional
    public void delete(Long id) {
        treeRepository.delete(findTree(id));
    }

    private Tree findTree(Long id) {
        return treeRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Tree not found: " + id));
    }

    private Zone findZone(Long id) {
        return zoneRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Zone not found: " + id));
    }

    private TreeResponse toResponse(Tree tree) {
        return new TreeResponse(
                tree.getId(),
                tree.getZone() == null ? null : tree.getZone().getId(),
                tree.getZone() == null ? null : tree.getZone().getCode(),
                tree.getVariety(),
                tree.getPlantingDate(),
                tree.getGrowthStage());
    }
}
