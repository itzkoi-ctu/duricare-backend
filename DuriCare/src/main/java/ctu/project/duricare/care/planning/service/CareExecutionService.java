package ctu.project.duricare.care.planning.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.care.planning.dto.CareActor;
import ctu.project.duricare.care.planning.dto.CareCommand;
import ctu.project.duricare.care.planning.dto.Nutrients;
import ctu.project.duricare.care.planning.exception.CarePlanFailure;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;

public final class CareExecutionService {
    public static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private final CarePlanRepository repository;
    private final NutritionLedgerService ledger;
    private final FertilizerDoseCalculator calculator;
    private final CareRuleService rules;
    private final Clock clock;

    public CareExecutionService(CarePlanRepository repository, NutritionLedgerService ledger,
            FertilizerDoseCalculator calculator, CareRuleService rules, Clock clock) {
        this.repository = repository;
        this.ledger = ledger;
        this.calculator = calculator;
        this.rules = rules;
        this.clock = clock;
    }

    public JsonNode complete(CareActor actor, CareCommand command) {
        JsonNode p = command.payload();
        var cycle = cycle(command);
        boolean correction = command.kind().equals("CORRECT_EXECUTION");
        Map<String, Object> previous = correction
                ? repository.execution(CareValue.uuid(p, "executionId"), command.zoneId())
                : null;
        UUID taskId = correction ? CarePlanRepository.uuid(previous, "task_id") : CareValue.uuid(p, "taskId");
        var task = repository.task(taskId, command.zoneId(), true);
        if (correction) {
            CarePlanRepository.state(task, "COMPLETED");
            CareValue.text(p, "reason", 2000);
            if (repository.hasCorrection(CarePlanRepository.uuid(previous, "id"))) {
                throw CarePlanFailure.conflict("CCP_STALE_CONTEXT");
            }
        } else {
            CarePlanRepository.expected(task, CareValue.version(p, "expectedTaskVersion", false));
            CarePlanRepository.state(task, "SCHEDULED");
        }
        if (!task.get("cycle_id").equals(cycle.get("id"))) {
            throw CarePlanFailure.conflict("CCP_STALE_CONTEXT");
        }
        Instant performed;
        try {
            performed = Instant.parse(CareValue.text(p, "performedAt", 40));
        } catch (RuntimeException invalid) {
            throw CarePlanFailure.invalid("performedAt");
        }
        LocalDate day = performed.atZone(ZONE).toLocalDate();
        if (performed.isAfter(clock.instant()) || day.isBefore(LocalDate.parse(cycle.get("start_date").toString()))
                || !day.isBefore(LocalDate.parse(cycle.get("end_date").toString()))) {
            throw CarePlanFailure.invalid("performedAt");
        }
        performed = performed.truncatedTo(ChronoUnit.MICROS);
        long count = CareValue.version(p, "actualTreeCount", false);
        if (count > 100000) {
            throw CarePlanFailure.invalid("actualTreeCount");
        }
        JsonNode payload = CarePlanRepository.json(task, "approved_payload");
        JsonNode products = p.get("actualProducts");
        Nutrients contribution = Nutrients.ZERO;
        String validation = "VALIDATED";
        if (payload.get("kind").asString().equals("FERTILIZE")) {
            contribution = calculator.calculate(CarePlanDocuments.products(products), count).total();
            if (!CareCommandCodec.canonical(payload.get("products")).equals(CareCommandCodec.canonical(products))) {
                validation = "REPORTED_NOT_VALIDATED";
            }
            try {
                JsonNode profile = CarePlanRepository.json(repository.profile(command.zoneId()).orElseThrow(),
                        "snapshot");
                var rule = rules.require(CareValue.uuid(payload, "ruleRevisionId"), profile, day);
                if (CareEnvelopeValidator.variable(rule)) {
                    rules.validateTask(rule, payload, day);
                    if (count != CareValue.version(payload, "treeCount", false)) {
                        validation = "REPORTED_NOT_VALIDATED";
                    }
                }
            } catch (CarePlanFailure unavailableRule) {
                validation = "REPORTED_NOT_VALIDATED";
            }
        } else if (!products.isArray() || !products.isEmpty()) {
            throw CarePlanFailure.invalid("actualProducts");
        }
        UUID executionId = UUID.randomUUID();
        long logId = repository.nextCareLogId();
        var values = new LinkedHashMap<String, Object>();
        values.putAll(Map.of("id", executionId, "task_id", taskId, "actuals", p, "contribution",
                CarePlanDocuments.nutrients(contribution), "performed_at", performed, "actor_id", actor.id(),
                "factual_validation", validation, "care_log_id", logId, "created_at", clock.instant()));
        values.put("corrects_execution_id", correction ? previous.get("id") : null);
        values.put("zone_id", command.zoneId());
        // The log FK is deferred. Inserting the immutable execution first lets the log trigger
        // distinguish this atomic managed projection from a new unstructured legacy application.
        repository.insert("ccp_execution", values);
        String title = payload.get("title").asString();
        if (payload.path("simulationOnly").asBoolean(false)) {
            title = "[MÔ PHỎNG / KIỂM THỬ] " + title;
        }
        repository.insertManagedCareLog(logId, command.zoneId(), correction ? "CARE_PLAN_CORRECTION" : "CARE_PLAN",
                (correction ? "Cải chính công việc: " : "Đã thực hiện công việc: ") + title, actor.email(), performed);
        long taskVersion = CareValue.next(CarePlanRepository.number(task, "version"));
        repository.update("ccp_task", taskId, Map.of("version", taskVersion, "state", "COMPLETED"));
        JsonNode document = CarePlanRepository.json(cycle, "document");
        boolean overBudget = document.has("ceilingTotal")
                && ledger.completed(cycle).plus(ledger.reserved(CarePlanRepository.uuid(cycle, "id"), null))
                        .exceeds(CarePlanDocuments.nutrients(document.get("ceilingTotal")));
        boolean review = overBudget || validation.equals("REPORTED_NOT_VALIDATED");
        long cycleVersion = CareValue.next(CarePlanRepository.number(cycle, "version"));
        repository.update("ccp_cycle", CarePlanRepository.uuid(cycle, "id"),
                Map.of("version", cycleVersion, "state", review ? "NEEDS_RECONCILIATION" : cycle.get("state")));
        return CarePlanDocuments.object().put("executionId", executionId.toString()).put("taskId", taskId.toString())
                .put("taskVersion", Long.toString(taskVersion)).put("cycleVersion", Long.toString(cycleVersion))
                .put("careLogId", Long.toString(logId)).put("performedAt", performed.toString())
                .put("reviewState", review ? "NEEDS_REVIEW" : "RECORDED").put("factualValidation", validation)
                .put("overBudget", overBudget).set("actualContribution", CarePlanDocuments.nutrients(contribution));
    }

    public JsonNode change(CareCommand command) {
        JsonNode p = command.payload();
        CareValue.text(p, "reason", 2000);
        var cycle = cycle(command);
        UUID id = CareValue.uuid(p, "taskId");
        var task = repository.task(id, command.zoneId(), true);
        CarePlanRepository.expected(task, CareValue.version(p, "expectedTaskVersion", false));
        CarePlanRepository.state(task, "SCHEDULED");
        if (!task.get("cycle_id").equals(cycle.get("id"))) {
            throw CarePlanFailure.conflict("CCP_STALE_CONTEXT");
        }
        long next = CareValue.next(CarePlanRepository.number(task, "version"));
        var updates = new LinkedHashMap<String, Object>();
        updates.put("version", next);
        String state = "SCHEDULED";
        if (command.kind().equals("SKIP_TASK")) {
            state = "SKIPPED";
            updates.put("state", state);
        } else {
            LocalDate day = CareValue.date(p, "newScheduledDate");
            if (day.isBefore(LocalDate.now(clock.withZone(CareExecutionService.ZONE)))
                    || day.isBefore(LocalDate.parse(cycle.get("start_date").toString()))
                    || !day.isBefore(LocalDate.parse(cycle.get("end_date").toString()))) {
                throw CarePlanFailure.invalid("newScheduledDate");
            }
            JsonNode payload = CarePlanRepository.json(task, "approved_payload");
            if (payload.get("kind").asString().equals("FERTILIZE")) {
                var profile = CarePlanRepository.json(repository.profile(command.zoneId()).orElseThrow(), "snapshot");
                JsonNode rule = rules.require(CareValue.uuid(payload, "ruleRevisionId"), profile, day);
                rules.validateTask(rule, payload, day);
                long spacing = CareValue.version(payload, "minimumSpacingDays", true);
                for (var other : repository.reserved(CarePlanRepository.uuid(cycle, "id"))) {
                    if (!other.get("id").equals(id)) {
                        var otherPayload = CarePlanRepository.json(other, "approved_payload");
                        if (otherPayload.get("kind").asString().equals("FERTILIZE") && Math.abs(ChronoUnit.DAYS
                                .between(day, LocalDate.parse(other.get("scheduled_date").toString()))) < spacing) {
                            throw new CarePlanFailure(422, "CCP_RULE_NOT_APPLICABLE");
                        }
                    }
                }
            }
            updates.put("scheduled_date", day);
            updates.put("schedule_generation", CareValue.next(CarePlanRepository.number(task, "schedule_generation")));
        }
        repository.update("ccp_task", id, updates);
        long cycleVersion = CareValue.next(CarePlanRepository.number(cycle, "version"));
        repository.update("ccp_cycle", CarePlanRepository.uuid(cycle, "id"), Map.of("version", cycleVersion));
        return CarePlanDocuments.object().put("taskId", id.toString()).put("version", Long.toString(next))
                .put("cycleVersion", Long.toString(cycleVersion)).put("state", state);
    }

    private Map<String, Object> cycle(CareCommand command) {
        var cycle = repository.cycle(command.zoneId(), true)
                .orElseThrow(() -> new CarePlanFailure(422, "CCP_NEEDS_INPUT"));
        CarePlanRepository.expected(cycle, CareValue.version(command.payload(), "expectedCycleVersion", false));
        return cycle;
    }
}
