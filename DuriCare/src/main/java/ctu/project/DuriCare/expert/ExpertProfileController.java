package ctu.project.DuriCare.expert;

import ctu.project.DuriCare.expert.ExpertDtos.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;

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
