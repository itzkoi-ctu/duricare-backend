package ctu.project.DuriCare.device.service;

import java.util.List;

import ctu.project.DuriCare.device.dto.TreeRequest;
import ctu.project.DuriCare.device.dto.TreeResponse;
import ctu.project.DuriCare.device.dto.UpdateGrowthStageRequest;

public interface ITreeService {
    TreeResponse create(TreeRequest request);

    TreeResponse getById(Long id);

    List<TreeResponse> getAll();

    TreeResponse update(Long id, TreeRequest request);

    TreeResponse updateGrowthStage(Long treeId, UpdateGrowthStageRequest request);

    void delete(Long id);
}
