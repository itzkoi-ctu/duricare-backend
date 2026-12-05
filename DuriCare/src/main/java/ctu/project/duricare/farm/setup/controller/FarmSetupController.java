package ctu.project.duricare.farm.setup.controller;

import java.net.URI;

import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.farm.setup.service.FarmSetupRules;
import ctu.project.duricare.farm.setup.service.IFarmSetupService;

@RestController
@RequestMapping("/api/admin/setup-operations")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class FarmSetupController {
    private final IFarmSetupService setup;
    @GetMapping("/{operationId}")
    public ResponseEntity<IFarmSetupService.Receipt> operation(@PathVariable String operationId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(setup.operation(FarmSetupRules.operation(operationId)));
    }

}
