package ctu.project.duricare.farm.setup.controller;

import java.net.URI;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;

import ctu.project.duricare.farm.setup.service.IFarmSetupService;

/** HTTP adaptation shared by Farm and OWNER creation, independent of controller instances. */
public final class FarmSetupResponses {
    private FarmSetupResponses() {
    }
    public static ResponseEntity<?> applied(IFarmSetupService.Applied result) {
        var r = result.receipt();
        return ResponseEntity.status(result.replayed() ? 200 : 201).location(URI.create(r.resourcePath()))
                .header("X-Setup-Operation-Id", r.operationId().toString())
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .cacheControl(CacheControl.noStore()).body(r.resource());
    }
}
