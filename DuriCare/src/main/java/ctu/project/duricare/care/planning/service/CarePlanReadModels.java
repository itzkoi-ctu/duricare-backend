package ctu.project.duricare.care.planning.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.care.planning.dto.Nutrients;
import ctu.project.duricare.care.planning.exception.CarePlanFailure;
import ctu.project.duricare.care.planning.repository.CarePlanReadRepository;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;

/** Bounded projections. Caller must authorize and provide one consistent database snapshot. */
public final class CarePlanReadModels {
    private final CarePlanRepository repository;
    private final NutritionLedgerService ledger;
    private final CareRuleService rules;
    private final Clock clock;

    public CarePlanReadModels(CarePlanRepository repository, CareRuleService rules, Clock clock) {
        this.repository = repository;
        this.ledger = new NutritionLedgerService(repository);
        this.rules = rules;
        this.clock = clock;
    }

    public JsonNode ledger(long zone) {
        var current = repository.cycle(zone, false);
        if (current.isEmpty()) {
            return CareCommandCodec.JSON.nullNode();
        }
        var cycle = current.get();
        var view = CarePlanDocuments.object().put("cycleId", cycle.get("id").toString())
                .put("cycleVersion", cycle.get("version").toString())
                .put("profileRevisionId", cycle.get("profile_revision_id").toString())
                .put("historyEpoch", cycle.get("history_epoch").toString())
                .put("reconciledEpoch", cycle.get("reconciled_epoch").toString())
                .put("capturedAt", clock.instant().toString())
                .put("semantics", "BASELINE_PLUS_EFFECTIVE_LEAVES_AND_SCHEDULED_RESERVATIONS");
        var profile = repository.profile((UUID) cycle.get("profile_revision_id"), zone);
        view.put("profileHash", profile.get("snapshot_hash").toString());
        for (String key : new String[]{"completedTotal", "reservedTotal", "reservedByPlan", "ceilingTotal"}) {
            view.putNull(key);
        }
        if (!"OPEN".equals(cycle.get("state")) || !cycle.get("history_epoch").equals(cycle.get("reconciled_epoch"))) {
            return view.put("status", "REVIEW_REQUIRED").put("reason", "CCP_HISTORY_UNRECONCILED");
        }
        try {
            var perPlan = new HashMap<UUID, Nutrients>();
            for (var task : repository.reserved((UUID) cycle.get("id"))) {
                UUID plan = (UUID) task.get("plan_id");
                Nutrients amount = CarePlanDocuments.nutrients(CarePlanRepository.json(task, "reservation"));
                perPlan.merge(plan, amount, Nutrients::plus);
            }
            Nutrients reserved = Nutrients.ZERO;
            var byPlan = CarePlanDocuments.object();
            for (var entry : perPlan.entrySet()) {
                reserved = reserved.plus(entry.getValue());
                byPlan.set(entry.getKey().toString(), CarePlanDocuments.nutrients(entry.getValue()));
            }
            view.set("completedTotal", CarePlanDocuments.nutrients(ledger.completed(cycle)));
            view.set("reservedTotal", CarePlanDocuments.nutrients(reserved));
            view.set("reservedByPlan", byPlan);
            var document = CarePlanRepository.json(cycle, "document");
            if (document.hasNonNull("ceilingTotal")) {
                view.set("ceilingTotal", document.get("ceilingTotal").deepCopy());
            }
            return view.put("status", "COMPLETE");
        } catch (CarePlanFailure unavailable) {
            for (String key : new String[]{"completedTotal", "reservedTotal", "reservedByPlan", "ceilingTotal"}) {
                view.putNull(key);
            }
            return view.put("status", "REVIEW_REQUIRED").put("reason", "CCP_HISTORY_UNRECONCILED");
        }
    }

    public JsonNode rule(long zone, UUID id, LocalDate day) {
        var profile = repository.profile(zone).orElseThrow(() -> new CarePlanFailure(422, "CCP_NEEDS_INPUT"));
        JsonNode artifact = rules.require(id, CarePlanRepository.json(profile, "snapshot"), day);
        var row = repository.rule(id);
        var view = CarePlanDocuments.object().put("ruleRevisionId", id.toString())
                .put("ruleKey", row.get("rule_key").toString()).put("version", row.get("revision").toString())
                .put("reviewState", row.get("review_state").toString())
                .put("artifactHash", row.get("artifact_hash").toString())
                .put("validFrom", row.get("valid_from").toString()).put("validUntil", row.get("valid_until").toString())
                .put("simulationOnly", artifact.path("simulationOnly").asBoolean(false));
        // Review reference is an operator identifier, not the reviewer's private evidence or identity.
        view.put("reviewReference", row.get("review_reference").toString());
        view.set("artifact", artifact.deepCopy());
        return view;
    }

    public JsonNode executions(long zone, UUID taskId) {
        var task = repository.task(taskId, zone, false);
        var reads = new CarePlanReadRepository(repository);
        String cycleVersion = reads.cycleVersion((UUID) task.get("cycle_id"));
        var rows = reads.executions(zone, taskId);
        var byId = new HashMap<UUID, Map<String, Object>>();
        var children = new HashMap<UUID, UUID>();
        UUID root = null;
        for (var row : rows) {
            UUID id = (UUID) row.get("id");
            byId.put(id, row);
            UUID parent = (UUID) row.get("corrects_execution_id");
            if (parent == null) {
                if (root != null) {
                    throw new CarePlanFailure(503, "CCP_STORE_UNAVAILABLE");
                }
                root = id;
            } else if (children.put(parent, id) != null) {
                throw new CarePlanFailure(503, "CCP_STORE_UNAVAILABLE");
            }
        }
        var entries = CareCommandCodec.JSON.createArrayNode();
        var seen = new HashSet<UUID>();
        UUID next = root, leaf = null;
        while (next != null) {
            if (!seen.add(next) || !byId.containsKey(next)) {
                throw new CarePlanFailure(503, "CCP_STORE_UNAVAILABLE");
            }
            var row = byId.get(next);
            ObjectNode view = CarePlanDocuments.object().put("executionId", next.toString())
                    .put("taskId", taskId.toString()).put("careLogId", row.get("care_log_id").toString())
                    .put("factualValidation", row.get("factual_validation").toString());
            if (row.get("corrects_execution_id") == null) {
                view.putNull("correctsExecutionId");
            } else {
                view.put("correctsExecutionId", row.get("corrects_execution_id").toString());
            }
            var actual = (ObjectNode) CarePlanRepository.json(row, "actuals").deepCopy();
            actual.remove("expectedCycleVersion");
            actual.remove("expectedTaskVersion");
            view.set("actuals", actual);
            view.set("contribution", CarePlanRepository.json(row, "contribution").deepCopy());
            view.set("performedAt", CarePlanDocuments.row(row).get("performed_at"));
            view.set("createdAt", CarePlanDocuments.row(row).get("created_at"));
            entries.add(view);
            leaf = next;
            next = children.get(next);
        }
        if (seen.size() != rows.size()) {
            throw new CarePlanFailure(503, "CCP_STORE_UNAVAILABLE");
        }
        var result = CarePlanDocuments.object().put("taskId", taskId.toString())
                .put("taskVersion", task.get("version").toString()).put("cycleVersion", cycleVersion)
                .put("observedAt", clock.instant().toString()).put("semantics", "ROOT_TO_CURRENT_LEAF");
        if (leaf == null) {
            result.putNull("effectiveExecutionId");
        } else {
            result.put("effectiveExecutionId", leaf.toString());
        }
        return result.set("entries", entries);
    }
}
