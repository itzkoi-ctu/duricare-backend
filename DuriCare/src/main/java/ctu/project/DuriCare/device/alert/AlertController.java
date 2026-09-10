package ctu.project.DuriCare.device.alert;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import ctu.project.DuriCare.device.exception.ResourceNotFoundException;

@RestController
@RequiredArgsConstructor
@Tag(name = "Alerts", description = "Read-only unresolved alerts, newest first")
public class AlertController {
    private final AlertQueryService alertQueryService;

    @GetMapping("/api/zones/{zoneCode}/alerts")
    @Operation(summary = "List unresolved alerts for one zone, newest first")
    public List<AlertResponse> getForZone(@PathVariable String zoneCode,
            @Parameter(description = "Only false is supported; defaults to false")
            @RequestParam(defaultValue = "false") boolean resolved) {
        requireUnresolved(resolved);
        return alertQueryService.getUnresolvedForZone(zoneCode);
    }

    @GetMapping("/api/alerts")
    @Operation(summary = "List unresolved alerts across all zones, newest first")
    public List<AlertResponse> getAll(
            @Parameter(description = "Only false is supported; defaults to false")
            @RequestParam(defaultValue = "false") boolean resolved) {
        requireUnresolved(resolved);
        return alertQueryService.getUnresolved();
    }

    private void requireUnresolved(boolean resolved) {
        if (resolved) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only resolved=false is supported");
        }
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public void handleZoneNotFound(ResourceNotFoundException exception) {
    }
}
