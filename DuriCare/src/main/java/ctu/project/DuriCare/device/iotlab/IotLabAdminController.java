package ctu.project.DuriCare.device.iotlab;

import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/iotlab")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class IotLabAdminController {
    private final IIotLabMappingService mappings;
    private final IotLabPoller poller;
    private final IotLabProperties properties;
    private final IIotLabRunLogService runLog;
    private final java.time.Clock iotLabClock;

    @GetMapping("/mappings")
    public List<IotLabMappingService.MappingResponse> list() {
        return mappings.list();
    }

    @PutMapping("/mappings")
    public IotLabMappingService.MappingResponse put(@Valid @RequestBody IotLabMappingService.MappingRequest request) {
        return mappings.put(request);
    }

    @DeleteMapping("/mappings")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@RequestParam @Positive Long id) {
        mappings.delete(id);
    }

    @PostMapping("/mappings/validate")
    public List<IotLabMappingService.Validation> validate() {
        return mappings.validate();
    }

    @PostMapping("/mappings/{id}/reset-progress")
    public IotLabMappingService.MappingResponse resetProgress(@PathVariable @Positive Long id,
                                                              @Valid @RequestBody(required = false) IotLabMappingService.ResetProgressRequest request) {
        return mappings.resetProgress(id, request);
    }

    @PostMapping("/sync")
    public ResponseEntity<IotLabPoller.Run> sync(@RequestParam(required = false) @Min(1) @Max(30) Integer days) {
        var run = poller.synchronize(days);
        return ResponseEntity.status("BUSY".equals(run.outcome()) ? 409 : "DISABLED".equals(run.outcome()) ? 409 : 200).body(run);
    }

    public record Status(boolean enabled, boolean running, IotLabPoller.Run lastRun,
                         List<IotLabMappingService.MappingResponse> mappings, java.time.Instant serverTime,
                         List<IotLabPoller.Run> recentRuns) {
    }

    @GetMapping("/status")
    public Status status() {
        var configured = mappings.list();
        return new Status(properties.isEnabled(), poller.isRunning(), poller.lastRun(), configured, iotLabClock.instant(), runLog.recentRuns());
    }

    @ExceptionHandler(IotLabException.class)
    ResponseEntity<Map<String, String>> controlled(IotLabException exception) {
        return ResponseEntity.status(400).body(Map.of("error", exception.getMessage()));
    }
}
