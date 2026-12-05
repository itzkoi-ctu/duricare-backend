package ctu.project.duricare.identity.expert.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.identity.expert.dto.ExpertDtos.ProfileResponse;
import ctu.project.duricare.identity.expert.service.IExpertService;

@RestController
@RequestMapping("/api/expert/profile")
@PreAuthorize("hasRole('EXPERT')")
@RequiredArgsConstructor
public class ExpertProfileController {
    private final IExpertService experts;

    @GetMapping
    public ProfileResponse own() {
        return experts.ownProfile();
    }
}
