package ctu.project.duricare.alerting.service;

/** Explicit evaluation use case shared by the ADMIN endpoint and the scheduled trigger. */
public interface IAgenticAlertEvaluationService {
    void evaluateZones();

    void evaluateZone(String zoneCode);
}
