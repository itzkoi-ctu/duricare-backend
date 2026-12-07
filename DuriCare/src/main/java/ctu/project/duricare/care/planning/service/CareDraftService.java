package ctu.project.duricare.care.planning.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.care.planning.dto.CareCommand;
import ctu.project.duricare.care.planning.dto.Nutrients;
import ctu.project.duricare.care.planning.exception.CarePlanFailure;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;

public final class CareDraftService {
    private final CarePlanRepository repository;
    private final CareRuleService rules;
    private final FertilizerDoseCalculator calculator;
    private final Clock clock;

    public CareDraftService(CarePlanRepository repository, CareRuleService rules, FertilizerDoseCalculator calculator,
            Clock clock) {
        this.repository = repository;
        this.rules = rules;
        this.calculator = calculator;
        this.clock = clock;
    }

    public JsonNode save(CareCommand command) {
        JsonNode p = command.payload();
        var cycle = repository.cycle(command.zoneId(), true)
                .orElseThrow(() -> new CarePlanFailure(422, "CCP_NEEDS_INPUT"));
        CarePlanRepository.expected(cycle, CareValue.version(p, "expectedCycleVersion", false));
        UUID planId = CareValue.uuid(p, "planId");
        var old = repository.optionalPlan(planId, command.zoneId());
        long expected = CareValue.version(p, "expectedPlanVersion", true);
        if (old.isPresent()) {
            CarePlanRepository.expected(old.get(), expected);
            CarePlanRepository.state(old.get(), "DRAFT");
        } else if (expected != 0) {
            throw CarePlanFailure.conflict("CCP_STALE_VERSION");
        }
        UUID profileId = CareValue.uuid(p, "profileRevisionId");
        var profileRow = repository.profile(profileId, command.zoneId());
        if (!repository.profile(command.zoneId()).orElseThrow().get("id").equals(profileId)
                || !cycle.get("profile_revision_id").equals(profileId)) {
            throw CarePlanFailure.conflict("CCP_STALE_CONTEXT");
        }
        JsonNode profile = CarePlanRepository.json(profileRow, "snapshot");
        LocalDate from = CareValue.date(p, "windowStart"), to = CareValue.date(p, "windowEnd");
        if (from.isAfter(to) || ChronoUnit.DAYS.between(from, to) >= 90
                || from.isBefore(LocalDate.parse(cycle.get("start_date").toString()))
                || !to.isBefore(LocalDate.parse(cycle.get("end_date").toString()))) {
            throw CarePlanFailure.invalid("window");
        }
        JsonNode proposed = p.get("proposedTasks");
        if (!proposed.isArray() || proposed.isEmpty() || proposed.size() > 100) {
            throw CarePlanFailure.invalid("proposedTasks");
        }
        String title = CareValue.text(p, "title", 160);
        UUID ruleId = p.get("ruleRevisionId").isNull() ? null : CareValue.uuid(p, "ruleRevisionId");
        ArrayNode tasks = CareCommandCodec.JSON.createArrayNode();
        Nutrients reservation = Nutrients.ZERO;
        var eventIds = new HashSet<String>();
        boolean numeric = false;
        for (JsonNode item : proposed) {
            CareCommandCodec.exact(item, Set.of("kind", "title", "scheduledDate", "ruleEventId", "note"));
            String kind = CareValue.text(item, "kind", 32);
            if (!Set.of("FERTILIZE", "IRRIGATION_CHECK", "INSPECT", "OTHER").contains(kind)) {
                throw CarePlanFailure.invalid("kind");
            }
            CareValue.text(item, "title", 160);
            LocalDate day = CareValue.date(item, "scheduledDate");
            if (day.isBefore(from) || day.isAfter(to)
                    || day.isBefore(LocalDate.now(clock.withZone(CareExecutionService.ZONE)))) {
                throw CarePlanFailure.invalid("scheduledDate");
            }
            ObjectNode task = (ObjectNode) item.deepCopy();
            task.put("taskId", UUID.randomUUID().toString());
            Nutrients total = Nutrients.ZERO;
            if (kind.equals("FERTILIZE")) {
                numeric = true;
                if (ruleId == null || !"OPEN".equals(cycle.get("state"))
                        || !cycle.get("history_epoch").equals(cycle.get("reconciled_epoch"))) {
                    throw CarePlanFailure.conflict("CCP_HISTORY_UNRECONCILED");
                }
                String eventId = CareValue.text(item, "ruleEventId", 160);
                if (!eventIds.add(eventId)) {
                    throw CarePlanFailure.invalid("ruleEventId");
                }
                var artifact = rules.require(ruleId, profile, day);
                var event = rules.event(artifact, eventId, day);
                task.put("simulationOnly", artifact.path("simulationOnly").asBoolean(false));
                var products = CarePlanDocuments.products(event.get("products"));
                var result = calculator.calculate(products, CareValue.version(profile, "treeCount", false));
                Nutrients maximum = CarePlanDocuments.nutrients(event.get("maximumPerTree"));
                Nutrients minimum = CarePlanDocuments.nutrients(event.get("minimumPerTree"));
                if (result.perTree().exceeds(maximum) || minimum.exceeds(result.perTree())) {
                    throw new CarePlanFailure(422, "CCP_INVALID_RECIPE");
                }
                task.set("products", event.get("products").deepCopy());
                task.set("perTreeNutrients", CarePlanDocuments.nutrients(result.perTree()));
                task.put("treeCount", profile.get("treeCount").asString());
                task.put("totalProductGrams", CareValue.plain(result.totalProductGrams()));
                task.put("minimumSpacingDays", CareValue.text(event, "minimumSpacingDays", 4));
                task.put("ruleRevisionId", ruleId.toString());
                total = result.total();
            } else if (!item.get("ruleEventId").isNull()) {
                throw CarePlanFailure.invalid("ruleEventId");
            }
            task.set("reservation", CarePlanDocuments.nutrients(total));
            reservation = reservation.plus(total);
            tasks.add(task);
        }
        var snapshot = CarePlanDocuments.object().put("planId", planId.toString()).put("title", title)
                .put("farmId", Long.toString(command.farmId())).put("zoneId", Long.toString(command.zoneId()))
                .put("cycleId", cycle.get("id").toString()).put("profileRevisionId", profileId.toString())
                .put("contextHistoryEpoch", cycle.get("history_epoch").toString())
                .put("profileHash", profileRow.get("snapshot_hash").toString())
                .put("treesHash", treesHash(command.zoneId())).put("numeric", numeric)
                .put("windowStart", from.toString()).put("windowEnd", to.toString());
        snapshot.set("profile", profile.deepCopy());
        snapshot.set("tasks", tasks);
        snapshot.set("reservationTotal", CarePlanDocuments.nutrients(reservation));
        if (numeric) {
            snapshot.put("ruleRevisionId", ruleId.toString());
            snapshot.put("ruleArtifactHash", repository.rule(ruleId).get("artifact_hash").toString());
        } else {
            snapshot.putNull("ruleRevisionId");
        }
        String hash = CareCommandCodec.hash("CCP-DRAFT-1\n" + CareCommandCodec.canonical(snapshot));
        UUID revisionId = UUID.randomUUID();
        long version = CareValue.next(expected);
        var head = new LinkedHashMap<String, Object>();
        head.put("version", version);
        head.put("current_revision_id", revisionId);
        if (old.isEmpty()) {
            head.putAll(Map.of("id", planId, "zone_id", command.zoneId(), "farm_id", command.farmId(), "cycle_id",
                    cycle.get("id"), "state", "DRAFT"));
            repository.insert("ccp_plan", head);
        } else {
            repository.update("ccp_plan", planId, head);
        }
        var revision = new LinkedHashMap<String, Object>();
        revision.putAll(Map.of("id", revisionId, "plan_id", planId, "number", version, "profile_revision_id", profileId,
                "context_history_epoch", cycle.get("history_epoch"), "snapshot", snapshot, "draft_hash", hash));
        revision.put("rule_revision_id", numeric ? ruleId : null);
        revision.put("zone_id", command.zoneId());
        repository.insert("ccp_plan_revision", revision);
        return CarePlanDocuments.object().put("planId", planId.toString()).put("version", Long.toString(version))
                .put("draftHash", hash).put("cycleVersion", cycle.get("version").toString()).set("snapshot", snapshot);
    }

    public String treesHash(long zone) {
        ArrayNode trees = CareCommandCodec.JSON.createArrayNode();
        var rows = repository.trees(zone);
        if (rows.size() > 100) {
            throw new CarePlanFailure(422, "CCP_NEEDS_INPUT");
        }
        for (var row : rows) {
            trees.add(CarePlanDocuments.row(row));
        }
        return CareCommandCodec.hash(CareCommandCodec.canonical(trees));
    }
}
