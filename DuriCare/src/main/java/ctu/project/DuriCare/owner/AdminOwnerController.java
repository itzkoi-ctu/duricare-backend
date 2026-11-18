package ctu.project.DuriCare.owner;

import ctu.project.DuriCare.owner.OwnerDtos.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/admin/owners") @PreAuthorize("hasRole('ADMIN')") @RequiredArgsConstructor
public class AdminOwnerController {
    private final IOwnerService owners;
    @GetMapping public OwnerPage list(@RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="20") int size,
                                     @RequestParam(required=false) Long farmId, @RequestParam(required=false) Boolean enabled) {
        return owners.list(page, size, farmId, enabled);
    }
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public OwnerResponse create(@Valid @RequestBody CreateRequest request) { return owners.create(request); }
    @GetMapping("/{id}") public OwnerResponse get(@PathVariable Long id) { return owners.get(id); }
    @PostMapping("/{id}/status") public OwnerResponse status(@PathVariable Long id, @Valid @RequestBody StatusRequest request) {
        return owners.status(id, request);
    }
    @GetMapping("/{id}/events") public EventPage events(@PathVariable Long id, @RequestParam(defaultValue="0") int page,
                                                       @RequestParam(defaultValue="20") int size) { return owners.events(id,page,size); }
}
