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
    private final org.springframework.beans.factory.ObjectProvider<ctu.project.DuriCare.device.setup.IFarmSetupService> setup;
    @GetMapping public OwnerPage list(@RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="20") int size,
                                     @RequestParam(required=false) Long farmId, @RequestParam(required=false) Boolean enabled) {
        return owners.list(page, size, farmId, enabled);
    }
    @PostMapping
    public org.springframework.http.ResponseEntity<?> create(@Valid @RequestBody CreateRequest request, @RequestHeader org.springframework.http.HttpHeaders headers) {
        var operation = ctu.project.DuriCare.device.setup.FarmSetupRules.operation(headers.get("Idempotency-Key"));
        if (operation == null) return org.springframework.http.ResponseEntity.status(201).body(owners.create(request));
        var service = setup.getIfAvailable();
        if (service == null) throw new ctu.project.DuriCare.device.setup.FarmSetupFailure(503, "FS_SCHEMA_NOT_READY");
        return ctu.project.DuriCare.device.setup.FarmSetupController.applied(service.createOwner(operation, request));
    }
    @GetMapping("/{id}") public OwnerResponse get(@PathVariable Long id) { return owners.get(id); }
    @PostMapping("/{id}/status") public OwnerResponse status(@PathVariable Long id, @Valid @RequestBody StatusRequest request) {
        return owners.status(id, request);
    }
    @GetMapping("/{id}/events") public EventPage events(@PathVariable Long id, @RequestParam(defaultValue="0") int page,
                                                       @RequestParam(defaultValue="20") int size) { return owners.events(id,page,size); }
}
