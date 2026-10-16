package ctu.project.DuriCare.device.alert;

import java.time.Instant;

import ctu.project.DuriCare.agent.scheduler.AgenticAlertScheduler;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Temporary dev/admin utilities for explicit maintenance and live verification.
 */
@RestController
@org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AlertAdminController {
    private final AlertCleanupService cleanupService;
    private final AgenticAlertScheduler scheduler;

    @PostMapping("/cleanup-alerts")
    public AlertCleanupService.CleanupResult cleanupAlerts() {
        return cleanupService.cleanup();
    }

    public record AssessmentRun(Instant startedAt, Instant finishedAt) {
    }

    @PostMapping("/agentic-alerts/evaluate")
    public AssessmentRun evaluateAlerts(@RequestParam(required = false) String zoneCode) {
        Instant startedAt = Instant.now();
        if (zoneCode == null) scheduler.evaluateZones();
        else scheduler.evaluateZone(zoneCode);
        // Completion is not proof that an alert was warranted; inspect overview and server logs.
        return new AssessmentRun(startedAt, Instant.now());
    }
}
