package ctu.project.duricare.care.planning.service;

import java.util.Map;
import java.util.UUID;

import ctu.project.duricare.care.planning.dto.Nutrients;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;

public final class NutritionLedgerService {
    private final CarePlanRepository repository;

    public NutritionLedgerService(CarePlanRepository repository) {
        this.repository = repository;
    }

    public Nutrients completed(Map<String, Object> cycle) {
        var document = CarePlanRepository.json(cycle, "document");
        Nutrients total = CarePlanDocuments.nutrients(document.get("baselineTotal"));
        for (var execution : repository.effectiveExecutions(CarePlanRepository.uuid(cycle, "id"))) {
            total = total.plus(CarePlanDocuments.nutrients(CarePlanRepository.json(execution, "contribution")));
        }
        return total;
    }

    public Nutrients reserved(UUID cycle, UUID excludePlan) {
        Nutrients total = Nutrients.ZERO;
        for (var task : repository.reserved(cycle)) {
            if (excludePlan == null || !excludePlan.equals(task.get("plan_id"))) {
                total = total.plus(CarePlanDocuments.nutrients(CarePlanRepository.json(task, "reservation")));
            }
        }
        return total;
    }
}
