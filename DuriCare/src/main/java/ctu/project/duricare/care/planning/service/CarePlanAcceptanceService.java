package ctu.project.duricare.care.planning.service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Map;
import java.util.UUID;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.care.planning.dto.CareCommand;
import ctu.project.duricare.care.planning.dto.Nutrients;
import ctu.project.duricare.care.planning.exception.CarePlanFailure;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;

public final class CarePlanAcceptanceService {
    private CareAiPlanSupport aiSupport;
    private final CarePlanRepository repository;
    private final CareDraftService drafts;
    private final CareRuleService rules;
    private final NutritionLedgerService ledger;
    private final FertilizerDoseCalculator calculator;

    public CarePlanAcceptanceService(CarePlanRepository repository, CareDraftService drafts, CareRuleService rules,
            NutritionLedgerService ledger, FertilizerDoseCalculator calculator) {
        this.repository = repository;
        this.drafts = drafts;
        this.rules = rules;
        this.ledger = ledger;
        this.calculator = calculator;
    }

    public JsonNode activate(CareCommand command) {
        JsonNode p = command.payload();
        if (!CareValue.bool(p, "reviewed")) {
            throw CarePlanFailure.invalid("reviewed");
        }
        var cycle = repository.cycle(command.zoneId(), true)
                .orElseThrow(() -> new CarePlanFailure(422, "CCP_NEEDS_INPUT"));
        CarePlanRepository.expected(cycle, CareValue.version(p, "expectedCycleVersion", false));
        UUID newId = CareValue.uuid(p, command.kind().equals("SUPERSEDE_PLAN") ? "newDraftPlanId" : "planId");
        UUID oldId = command.kind().equals("SUPERSEDE_PLAN") ? CareValue.uuid(p, "oldPlanId") : null;
        var ids = new ArrayList<UUID>();
        ids.add(newId);
        if (oldId != null) {
            if (oldId.equals(newId)) {
                throw CarePlanFailure.invalid("newDraftPlanId");
            }
            ids.add(oldId);
        }
        ids.sort(Comparator.comparing(UUID::toString));
        Map<String, Object> plan = null, old = null;
        for (UUID id : ids) {
            var row = repository.plan(id, command.zoneId(), true);
            if (id.equals(newId)) {
                plan = row;
            } else {
                old = row;
            }
        }
        CarePlanRepository.expected(plan,
                CareValue.version(p, oldId == null ? "expectedPlanVersion" : "expectedNewVersion", false));
        CarePlanRepository.state(plan, "DRAFT");
        if (old != null) {
            CarePlanRepository.expected(old, CareValue.version(p, "expectedOldVersion", false));
            CarePlanRepository.state(old, "ACTIVE");
            if (!old.get("cycle_id").equals(cycle.get("id"))) {
                throw CarePlanFailure.conflict("CCP_STALE_CONTEXT");
            }
        }
        var revision = repository.revision(CarePlanRepository.uuid(plan, "current_revision_id"));
        JsonNode snapshot = CarePlanRepository.json(revision, "snapshot");
        if (!CareValue.text(p, "draftHash", 64).equals(revision.get("draft_hash"))
                || !CareCommandCodec.hash("CCP-DRAFT-1\n" + CareCommandCodec.canonical(snapshot))
                        .equals(revision.get("draft_hash"))
                || !snapshot.get("treesHash").asString().equals(drafts.treesHash(command.zoneId()))
                || !snapshot.get("contextHistoryEpoch").asString().equals(cycle.get("history_epoch").toString())
                || !cycle.get("id").equals(plan.get("cycle_id"))) {
            throw CarePlanFailure.conflict("CCP_STALE_CONTEXT");
        }
        var profile = repository.profile(command.zoneId()).orElseThrow();
        if (!profile.get("id").toString().equals(snapshot.get("profileRevisionId").asString())
                || !profile.get("snapshot_hash").equals(snapshot.get("profileHash").asString())) {
            throw CarePlanFailure.conflict("CCP_STALE_CONTEXT");
        }
        if (snapshot.has("aiContext")) {
            if (aiSupport == null) {
                throw new CarePlanFailure(503, "CCPA_SCHEMA_NOT_READY");
            }
            aiSupport.validateActivation(command.zoneId(), snapshot);
        }
        ObjectNode document = (ObjectNode) CarePlanRepository.json(cycle, "document").deepCopy();
        boolean numeric = snapshot.get("numeric").asBoolean();
        if (numeric) {
            CarePlanRepository.state(cycle, "OPEN");
            if (!cycle.get("history_epoch").equals(cycle.get("reconciled_epoch"))) {
                throw CarePlanFailure.conflict("CCP_HISTORY_UNRECONCILED");
            }
            UUID ruleId = CareValue.uuid(snapshot, "ruleRevisionId");
            if (document.hasNonNull("ruleRevisionId")
                    && !ruleId.toString().equals(document.get("ruleRevisionId").asString())) {
                throw new CarePlanFailure(422, "CCP_NEEDS_AGRONOMIC_REVIEW");
            }
            for (JsonNode task : snapshot.get("tasks")) {
                if (task.path("kind").asString().equals("FERTILIZE")) {
                    var rule = rules.require(ruleId, snapshot.get("profile"), CareValue.date(task, "scheduledDate"));
                    if (!repository.rule(ruleId).get("artifact_hash")
                            .equals(snapshot.get("ruleArtifactHash").asString())) {
                        throw CarePlanFailure.conflict("CCP_STALE_CONTEXT");
                    }
                    rules.validateTask(rule, task, CareValue.date(task, "scheduledDate"));
                    Nutrients ceiling = CarePlanDocuments.nutrients(rule.get("ceilingPerTree"))
                            .times(new BigDecimal(snapshot.get("profile").get("treeCount").asString()));
                    document.set("ceilingTotal", CarePlanDocuments.nutrients(ceiling));
                }
            }
            document.put("ruleRevisionId", ruleId.toString());
            document.set("frozenProfile", snapshot.get("profile").deepCopy());
            calculator.requireBudget(ledger.completed(cycle),
                    ledger.reserved(CarePlanRepository.uuid(cycle, "id"), oldId),
                    CarePlanDocuments.nutrients(snapshot.get("reservationTotal")),
                    CarePlanDocuments.nutrients(document.get("ceilingTotal")));
            requireSpacingAndUnusedEvents(cycle, snapshot, oldId);
        }
        if (old != null) {
            cancelTasks(oldId);
            repository.update("ccp_plan", oldId, Map.of("version",
                    CareValue.next(CarePlanRepository.number(old, "version")), "state", "SUPERSEDED"));
        }
        for (JsonNode task : snapshot.get("tasks")) {
            repository.insert("ccp_task",
                    Map.ofEntries(Map.entry("id", CareValue.uuid(task, "taskId")), Map.entry("plan_id", newId),
                            Map.entry("plan_revision_id", revision.get("id")), Map.entry("zone_id", command.zoneId()),
                            Map.entry("farm_id", command.farmId()), Map.entry("cycle_id", cycle.get("id")),
                            Map.entry("version", 1L), Map.entry("state", "SCHEDULED"),
                            Map.entry("scheduled_date", CareValue.date(task, "scheduledDate")),
                            Map.entry("schedule_generation", 1L), Map.entry("approved_payload", task),
                            Map.entry("reservation", task.get("reservation"))));
        }
        long nextPlan = CareValue.next(CarePlanRepository.number(plan, "version"));
        long nextCycle = CareValue.next(CarePlanRepository.number(cycle, "version"));
        repository.update("ccp_plan", newId, Map.of("version", nextPlan, "state", "ACTIVE"));
        repository.update("ccp_cycle", CarePlanRepository.uuid(cycle, "id"),
                Map.of("version", nextCycle, "document", document));
        return CarePlanDocuments.object().put("planId", newId.toString()).put("version", Long.toString(nextPlan))
                .put("cycleVersion", Long.toString(nextCycle)).put("state", "ACTIVE").set("approvedSnapshot", snapshot);
    }

    public void aiSupport(CareAiPlanSupport support) {
        this.aiSupport = support;
    }

    public JsonNode cancel(CareCommand command) {
        JsonNode p = command.payload();
        CareValue.text(p, "reason", 2000);
        var cycle = repository.cycle(command.zoneId(), true).orElseThrow();
        CarePlanRepository.expected(cycle, CareValue.version(p, "expectedCycleVersion", false));
        UUID id = CareValue.uuid(p, "planId");
        var plan = repository.plan(id, command.zoneId(), true);
        CarePlanRepository.expected(plan, CareValue.version(p, "expectedPlanVersion", false));
        if (!(plan.get("state").equals("DRAFT") || plan.get("state").equals("ACTIVE"))) {
            throw CarePlanFailure.conflict("CCP_PLAN_STATE");
        }
        cancelTasks(id);
        long next = CareValue.next(CarePlanRepository.number(plan, "version"));
        repository.update("ccp_plan", id, Map.of("version", next, "state", "CANCELLED"));
        long cycleVersion = CareValue.next(CarePlanRepository.number(cycle, "version"));
        repository.update("ccp_cycle", CarePlanRepository.uuid(cycle, "id"), Map.of("version", cycleVersion));
        return CarePlanDocuments.object().put("planId", id.toString()).put("version", Long.toString(next))
                .put("cycleVersion", Long.toString(cycleVersion)).put("state", "CANCELLED");
    }

    private void cancelTasks(UUID plan) {
        for (var task : repository.tasks(plan)) {
            if (task.get("state").equals("SCHEDULED")) {
                repository.update("ccp_task", CarePlanRepository.uuid(task, "id"), Map.of("state", "CANCELLED",
                        "version", CareValue.next(CarePlanRepository.number(task, "version"))));
            }
        }
    }

    private void requireSpacingAndUnusedEvents(Map<String, Object> cycle, JsonNode snapshot, UUID exclude) {
        var prior = new ArrayList<JsonNode>();
        for (var task : repository.reserved(CarePlanRepository.uuid(cycle, "id"))) {
            if (exclude == null || !exclude.equals(task.get("plan_id"))) {
                var scheduled = (ObjectNode) CarePlanRepository.json(task, "approved_payload").deepCopy();
                scheduled.put("scheduledDate", task.get("scheduled_date").toString());
                prior.add(scheduled);
            }
        }
        for (var execution : repository.effectiveExecutions(CarePlanRepository.uuid(cycle, "id"))) {
            var task = repository.task(CarePlanRepository.uuid(execution, "task_id"),
                    CarePlanRepository.number(cycle, "zone_id"), false);
            var historical = (ObjectNode) CarePlanRepository.json(task, "approved_payload").deepCopy();
            historical.put("scheduledDate", ((Timestamp) execution.get("performed_at")).toInstant()
                    .atZone(CareExecutionService.ZONE).toLocalDate().toString());
            prior.add(historical);
        }
        for (JsonNode task : snapshot.get("tasks")) {
            if (!task.path("kind").asString().equals("FERTILIZE")) {
                continue;
            }
            for (JsonNode other : prior) {
                if (other.path("kind").asString().equals("FERTILIZE")) {
                    long spacing = Math.max(CareValue.version(task, "minimumSpacingDays", true),
                            CareValue.version(other, "minimumSpacingDays", true));
                    if ((!task.has("envelopeVersion") && task.get("ruleEventId").equals(other.get("ruleEventId")))
                            || Math.abs(ChronoUnit.DAYS.between(CareValue.date(task, "scheduledDate"),
                                    CareValue.date(other, "scheduledDate"))) < spacing) {
                        throw new CarePlanFailure(422, "CCP_RULE_NOT_APPLICABLE");
                    }
                }
            }
            if (task.has("envelopeVersion")) {
                long uses = prior.stream()
                        .filter(other -> other.path("kind").asString().equals("FERTILIZE")
                                && task.get("ruleEventId").equals(other.get("ruleEventId"))
                                && task.get("ruleRevisionId").equals(other.get("ruleRevisionId")))
                        .count();
                if (uses >= CareValue.version(task, "maximumEvents", false)) {
                    throw new CarePlanFailure(422, "CCP_RULE_NOT_APPLICABLE");
                }
            }
            prior.add(task);
        }
    }
}
