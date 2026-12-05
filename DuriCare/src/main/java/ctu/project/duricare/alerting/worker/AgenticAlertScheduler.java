package ctu.project.duricare.alerting.worker;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import ctu.project.duricare.alerting.service.IAgenticAlertEvaluationService;

/** Timing adapter only; all evaluations share the service's existing synchronized boundary. */
@Component
@RequiredArgsConstructor
public class AgenticAlertScheduler {
    private final IAgenticAlertEvaluationService evaluationService;

    @Scheduled(fixedRateString = "${agentic-alert.interval-ms:14400000}", initialDelayString = "${agentic-alert.initial-delay-ms:0}")
    public void evaluateZones() {
        evaluationService.evaluateZones();
    }
}
