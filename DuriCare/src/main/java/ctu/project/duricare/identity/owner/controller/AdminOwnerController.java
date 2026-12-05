package ctu.project.duricare.identity.owner.controller;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.farm.setup.controller.FarmSetupResponses;
import ctu.project.duricare.farm.setup.exception.FarmSetupFailure;
import ctu.project.duricare.farm.setup.service.FarmSetupRules;
import ctu.project.duricare.farm.setup.service.IFarmSetupService;
import ctu.project.duricare.identity.owner.dto.OwnerDtos.CreateRequest;
import ctu.project.duricare.identity.owner.dto.OwnerDtos.EventPage;
import ctu.project.duricare.identity.owner.dto.OwnerDtos.OwnerPage;
import ctu.project.duricare.identity.owner.dto.OwnerDtos.OwnerResponse;
import ctu.project.duricare.identity.owner.dto.OwnerDtos.StatusRequest;
import ctu.project.duricare.identity.owner.service.IOwnerService;

@RestController
@RequestMapping("/api/admin/owners")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminOwnerController {
    private final IOwnerService owners;
    private final ObjectProvider<IFarmSetupService> setup;
    @GetMapping
    public OwnerPage list(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) Long farmId, @RequestParam(required = false) Boolean enabled) {
        return owners.list(page, size, farmId, enabled);
    }
    @PostMapping
    public ResponseEntity<?> create(@Valid @RequestBody CreateRequest request, @RequestHeader HttpHeaders headers) {
        var operation = FarmSetupRules.operation(headers.get("Idempotency-Key"));
        if (operation == null) {
            return ResponseEntity.status(201).body(owners.create(request));
        }
        var service = setup.getIfAvailable();
        if (service == null) {
            throw new FarmSetupFailure(503, "FS_SCHEMA_NOT_READY");
        }
        return FarmSetupResponses.applied(service.createOwner(operation, request));
    }
    @GetMapping("/{id}")
    public OwnerResponse get(@PathVariable Long id) {
        return owners.get(id);
    }
    @PostMapping("/{id}/status")
    public OwnerResponse status(@PathVariable Long id, @Valid @RequestBody StatusRequest request) {
        return owners.status(id, request);
    }
    @GetMapping("/{id}/events")
    public EventPage events(@PathVariable Long id, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return owners.events(id, page, size);
    }
}
