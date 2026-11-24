package ctu.project.DuriCare.device.setup;

import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/setup-operations")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class FarmSetupController {
    private final IFarmSetupService setup;
    @GetMapping("/{operationId}")
    public ResponseEntity<IFarmSetupService.Receipt> operation(@PathVariable String operationId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(setup.operation(FarmSetupRules.operation(operationId)));
    }
    public static ResponseEntity<?> applied(IFarmSetupService.Applied result) {
        var r = result.receipt();
        return ResponseEntity.status(result.replayed() ? 200 : 201).location(URI.create(r.resourcePath()))
                .header("X-Setup-Operation-Id", r.operationId().toString()).header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .cacheControl(CacheControl.noStore()).body(r.resource());
    }
}
