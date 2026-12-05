package ctu.project.duricare.farm.controller;

import java.util.List;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.farm.dto.FarmRequest;
import ctu.project.duricare.farm.dto.FarmResponse;
import ctu.project.duricare.farm.service.IFarmService;
import ctu.project.duricare.farm.setup.controller.FarmSetupResponses;
import ctu.project.duricare.farm.setup.exception.FarmSetupFailure;
import ctu.project.duricare.farm.setup.service.FarmSetupRules;
import ctu.project.duricare.farm.setup.service.IFarmSetupService;

@RestController
@PreAuthorize("hasRole('ADMIN')")
@RequestMapping("/api/farms")
@RequiredArgsConstructor
public class FarmController {
    private final IFarmService farmService;
    private final ObjectProvider<IFarmSetupService> setup;

    @PostMapping
    public ResponseEntity<?> create(@RequestBody FarmRequest request, @RequestHeader HttpHeaders headers) {
        var operation = FarmSetupRules.operation(headers.get("Idempotency-Key"));
        if (operation == null) {
            return ResponseEntity.status(201).body(farmService.create(request));
        }
        var service = setup.getIfAvailable();
        if (service == null) {
            throw new FarmSetupFailure(503, "FS_SCHEMA_NOT_READY");
        }
        return FarmSetupResponses.applied(service.createFarm(operation, request));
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
