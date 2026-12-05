package ctu.project.duricare.alerting.controller;

import java.time.Instant;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.alerting.service.AlertCleanupService;
import ctu.project.duricare.alerting.service.IAgenticAlertEvaluationService;

/**
 * Temporary dev/admin utilities for explicit maintenance and live verification.
 */
@RestController
@PreAuthorize("hasRole('ADMIN')")
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AlertAdminController {
    private final AlertCleanupService cleanupService;
    private final IAgenticAlertEvaluationService evaluationService;

    @PostMapping("/cleanup-alerts")
    public AlertCleanupService.CleanupResult cleanupAlerts() {
        return cleanupService.cleanup();
    }

    public record AssessmentRun(Instant startedAt, Instant finishedAt) {
    }

    @PostMapping("/agentic-alerts/evaluate")
    public AssessmentRun evaluateAlerts(@RequestParam(required = false) String zoneCode) {
        Instant startedAt = Instant.now();
        if (zoneCode == null) {
            evaluationService.evaluateZones();
        } else {
            evaluationService.evaluateZone(zoneCode);
        }
        // Completion is not proof that an alert was warranted; inspect overview and server logs.
        return new AssessmentRun(startedAt, Instant.now());
    }
}
