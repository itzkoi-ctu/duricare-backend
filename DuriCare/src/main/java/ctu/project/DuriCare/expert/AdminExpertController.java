package ctu.project.DuriCare.expert;

import ctu.project.DuriCare.expert.ExpertDtos.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.HttpStatus;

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
    public ProfilePage list(@RequestParam(defaultValue = "0") int page,
                            @RequestParam(defaultValue = "20") int size) {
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
