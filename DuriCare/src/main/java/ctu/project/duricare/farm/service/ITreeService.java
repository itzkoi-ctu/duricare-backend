package ctu.project.duricare.farm.service;

import java.util.List;

import ctu.project.duricare.farm.dto.TreeRequest;
import ctu.project.duricare.farm.dto.TreeResponse;
import ctu.project.duricare.farm.dto.UpdateGrowthStageRequest;

public interface ITreeService {
    TreeResponse create(TreeRequest request);

    TreeResponse getById(Long id);

    List<TreeResponse> getAll();

    TreeResponse update(Long id, TreeRequest request);

    TreeResponse updateGrowthStage(Long treeId, UpdateGrowthStageRequest request);

    void delete(Long id);
}
