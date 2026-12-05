package ctu.project.duricare.telemetry.iotlab.controller;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;
import ctu.project.duricare.telemetry.iotlab.exception.IotLabException;
import ctu.project.duricare.telemetry.iotlab.service.IIotLabMappingService;
import ctu.project.duricare.telemetry.iotlab.service.IIotLabRunLogService;
import ctu.project.duricare.telemetry.iotlab.service.IotLabMappingService;
import ctu.project.duricare.telemetry.iotlab.worker.IotLabPoller;

@RestController
@RequestMapping("/api/admin/iotlab")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class IotLabAdminController {
    private final IIotLabMappingService mappings;
    private final IotLabPoller poller;
    private final IotLabProperties properties;
    private final IIotLabRunLogService runLog;
    private final Clock iotLabClock;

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
        return ResponseEntity.status("BUSY".equals(run.outcome()) ? 409 : "DISABLED".equals(run.outcome()) ? 409 : 200)
                .body(run);
    }

    public record Status(boolean enabled, boolean running, IotLabPoller.Run lastRun,
            List<IotLabMappingService.MappingResponse> mappings, Instant serverTime,
            List<IotLabPoller.Run> recentRuns) {
    }

    @GetMapping("/status")
    public Status status() {
        var configured = mappings.list();
        return new Status(properties.isEnabled(), poller.isRunning(), poller.lastRun(), configured,
                iotLabClock.instant(), runLog.recentRuns());
    }

    @ExceptionHandler(IotLabException.class)
    ResponseEntity<Map<String, String>> controlled(IotLabException exception) {
        return ResponseEntity.status(400).body(Map.of("error", exception.getMessage()));
    }
}
