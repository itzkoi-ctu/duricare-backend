package ctu.project.DuriCare.device.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.DuriCare.device.dto.TreeRequest;
import ctu.project.DuriCare.device.dto.TreeResponse;
import ctu.project.DuriCare.device.dto.UpdateGrowthStageRequest;
import ctu.project.DuriCare.device.service.ITreeService;
import lombok.RequiredArgsConstructor;

@RestController
@org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
@RequestMapping("/api/trees")
@RequiredArgsConstructor
public class TreeController {
    private final ITreeService treeService;
    private final ctu.project.DuriCare.auth.CurrentUserContext currentUser;
    private final ctu.project.DuriCare.device.repository.TreeRepository trees;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TreeResponse create(@RequestBody TreeRequest request) {
        return treeService.create(request);
    }

    @GetMapping("/{id}")
    public TreeResponse getById(@PathVariable Long id) {
        return treeService.getById(id);
    }

    @GetMapping
    public List<TreeResponse> getAll() {
        return treeService.getAll();
    }

    @PutMapping("/{id}")
    public TreeResponse update(@PathVariable Long id, @RequestBody TreeRequest request) {
        return treeService.update(id, request);
    }

    /**
     * Update the growth stage OF THE ZONE (represented by this tree).
     */
    @PatchMapping("/{id}/growth-stage")
    @org.springframework.security.access.prepost.PreAuthorize("hasAnyRole('ADMIN', 'OWNER')")
    public TreeResponse updateGrowthStage(
            @PathVariable Long id,
            @RequestBody UpdateGrowthStageRequest request) {
        currentUser.assertZoneAccess(trees.findZoneCodeById(id)
                .orElseThrow(() -> new ctu.project.DuriCare.device.exception.ResourceNotFoundException("Tree not found")));
        return treeService.updateGrowthStage(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        treeService.delete(id);
    }
}
