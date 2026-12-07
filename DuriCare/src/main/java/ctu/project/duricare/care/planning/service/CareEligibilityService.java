package ctu.project.duricare.care.planning.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import tools.jackson.databind.JsonNode;

import ctu.project.duricare.care.planning.exception.CarePlanFailure;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;

/** Daily view reads existing snapshots only. No model, provider fetch, automatic replan or device command. */
public final class CareEligibilityService {
    private final CarePlanRepository repository;
    private final CareRuleService rules;
    private final Clock clock;

    public CareEligibilityService(CarePlanRepository repository, CareRuleService rules, Clock clock) {
        this.repository = repository;
        this.rules = rules;
        this.clock = clock;
    }

    public JsonNode inspect(Map<String, Object> task) {
        var result = CarePlanDocuments.object().put("taskId", task.get("id").toString())
                .put("asOf", clock.instant().toString()).put("expiresAt", clock.instant().plusSeconds(300).toString())
                .put("state", "REVIEW_REQUIRED").put("reason", "CCP_FIELD_CONDITIONS_REQUIRE_REVIEW")
                .put("providerFetchPerformed", false).put("modelInvoked", false);
        if (!task.get("state").equals("SCHEDULED")) {
            return result.put("state", "HOLD").put("reason", "CCP_TASK_NOT_SCHEDULED");
        }
        if (LocalDate.parse(task.get("scheduled_date").toString())
                .isAfter(LocalDate.now(clock.withZone(CareExecutionService.ZONE)))) {
            return result.put("state", "UNASSESSED").put("reason", "CCP_NOT_DUE");
        }
        var cycle = repository.cycle(CarePlanRepository.number(task, "zone_id"), false);
        if (cycle.isEmpty() || !cycle.get().get("state").equals("OPEN")) {
            return result.put("state", "HOLD").put("reason", "CCP_HISTORY_UNRECONCILED");
        }
        var revision = repository.revision(CarePlanRepository.uuid(task, "plan_revision_id"));
        var profile = repository.profile(CarePlanRepository.number(task, "zone_id"));
        if (profile.isEmpty() || !profile.get().get("id").equals(revision.get("profile_revision_id"))) {
            return result.put("state", "HOLD").put("reason", "CCP_STALE_CONTEXT");
        }
        JsonNode payload = CarePlanRepository.json(task, "approved_payload");
        if (payload.get("kind").asString().equals("FERTILIZE")) {
            try {
                rules.require(CareValue.uuid(payload, "ruleRevisionId"),
                        CarePlanRepository.json(profile.get(), "snapshot"),
                        LocalDate.now(clock.withZone(CareExecutionService.ZONE)));
            } catch (CarePlanFailure missing) {
                return result.put("state", "HOLD").put("reason", missing.getMessage());
            }
        }
        // A rule's recipe alone does not certify weather/soil calibration or irrigation readiness.
        // Until a separately reviewed field-check adapter supplies all required evidence, fail closed.
        return result;
    }
}
