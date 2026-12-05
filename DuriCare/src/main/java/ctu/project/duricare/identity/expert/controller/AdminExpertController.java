package ctu.project.duricare.identity.expert.controller;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.identity.expert.dto.ExpertDtos.CreateRequest;
import ctu.project.duricare.identity.expert.dto.ExpertDtos.ProfilePage;
import ctu.project.duricare.identity.expert.dto.ExpertDtos.ProfileResponse;
import ctu.project.duricare.identity.expert.dto.ExpertDtos.TransitionRequest;
import ctu.project.duricare.identity.expert.service.IExpertService;

@RestController
@RequestMapping("/api/admin/experts")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminExpertController {
    private final IExpertService experts;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProfileResponse create(@Valid @RequestBody CreateRequest request) {
        return experts.create(request);
    }

    @GetMapping
    public ProfilePage list(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return experts.list(page, size);
    }

    @GetMapping("/{id}")
    public ProfileResponse get(@PathVariable Long id) {
        return experts.get(id);
    }

    @PostMapping("/{id}/verify")
    public ProfileResponse verify(@PathVariable Long id, @Valid @RequestBody TransitionRequest request) {
        return experts.verify(id, request);
    }

    @PostMapping("/{id}/suspend")
    public ProfileResponse suspend(@PathVariable Long id, @Valid @RequestBody TransitionRequest request) {
        return experts.suspend(id, request);
    }
}
