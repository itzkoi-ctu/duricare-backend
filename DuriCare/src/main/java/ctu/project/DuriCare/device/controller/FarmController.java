package ctu.project.DuriCare.device.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.DuriCare.device.dto.FarmRequest;
import ctu.project.DuriCare.device.dto.FarmResponse;
import ctu.project.DuriCare.device.service.IFarmService;
import lombok.RequiredArgsConstructor;

@RestController
@org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
@RequestMapping("/api/farms")
@RequiredArgsConstructor
public class FarmController {
    private final IFarmService farmService;
    private final org.springframework.beans.factory.ObjectProvider<ctu.project.DuriCare.device.setup.IFarmSetupService> setup;

    @PostMapping
    public org.springframework.http.ResponseEntity<?> create(@RequestBody FarmRequest request, @org.springframework.web.bind.annotation.RequestHeader org.springframework.http.HttpHeaders headers) {
        var operation = ctu.project.DuriCare.device.setup.FarmSetupRules.operation(headers.get("Idempotency-Key"));
        if (operation == null) return org.springframework.http.ResponseEntity.status(201).body(farmService.create(request));
        var service = setup.getIfAvailable();
        if (service == null) throw new ctu.project.DuriCare.device.setup.FarmSetupFailure(503, "FS_SCHEMA_NOT_READY");
        return ctu.project.DuriCare.device.setup.FarmSetupController.applied(service.createFarm(operation, request));
    }

    @GetMapping("/{id}")
    public FarmResponse getById(@PathVariable Long id) {
        return farmService.getById(id);
    }

    @GetMapping
    public List<FarmResponse> getAll() {
        return farmService.getAll();
    }

    @PutMapping("/{id}")
    public FarmResponse update(@PathVariable Long id, @RequestBody FarmRequest request) {
        return farmService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        farmService.delete(id);
    }
}
