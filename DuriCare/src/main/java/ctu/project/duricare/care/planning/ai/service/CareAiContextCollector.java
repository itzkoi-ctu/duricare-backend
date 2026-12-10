package ctu.project.duricare.care.planning.ai.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.care.planning.ai.repository.CareAiContextRepository;
import ctu.project.duricare.care.planning.exception.CarePlanFailure;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;
import ctu.project.duricare.care.planning.service.CareCommandCodec;
import ctu.project.duricare.care.planning.service.CareBudgetPreviewService;
import ctu.project.duricare.care.planning.service.CareEnvelopeValidator;
import ctu.project.duricare.care.planning.service.CareExecutionService;
import ctu.project.duricare.care.planning.service.CarePlanDocuments;
import ctu.project.duricare.care.planning.service.CarePlanReadModels;
import ctu.project.duricare.care.planning.service.CareRuleService;
import ctu.project.duricare.care.planning.service.CareValue;

/** Database-only snapshot. The caller supplies the authorized consistent transaction. */
public final class CareAiContextCollector {
    private final CarePlanRepository store;
    private final CareRuleService rules;
    private final Clock clock;
    private final CareBudgetPreviewService budgetPreview;

    public CareAiContextCollector(CarePlanRepository store, CareRuleService rules, Clock clock) {
        this.store = store;
        this.rules = rules;
        this.clock = clock;
        this.budgetPreview = new CareBudgetPreviewService(store, rules, clock);
    }

    CareBudgetPreviewService budgetPreview() {
        return budgetPreview;
    }

    public static void requireCycleWindow(JsonNode request, Map<String, Object> cycle) {
        LocalDate start = CareValue.date(request, "windowStart");
        LocalDate end = CareValue.date(request, "windowEnd");
        if (start.isBefore(LocalDate.parse(cycle.get("start_date").toString()))
                || !end.isBefore(LocalDate.parse(cycle.get("end_date").toString()))) {
            throw new CareAiFailure(422, "CCPA_WINDOW_OUTSIDE_CYCLE");
        }
    }

    public ObjectNode capture(long zone, JsonNode request) {
        return capture(zone, request, false);
    }

    ObjectNode captureRead(long zone, JsonNode request) {
        return capture(zone, request, true);
    }

    private ObjectNode capture(long zone, JsonNode request, boolean read) {
        var profile = store.profile(zone).orElseThrow(() -> new CareAiFailure(422, "CCPA_NEEDS_INPUT"));
        var cycle = store.cycle(zone, false).orElseThrow(() -> new CareAiFailure(422, "CCPA_NEEDS_INPUT"));
        if (!profile.get("snapshot_hash").equals(request.get("expectedProfileHash").asString())
                || !cycle.get("version").toString().equals(request.get("expectedCycleVersion").asString())
                || !profile.get("id").equals(cycle.get("profile_revision_id"))) {
            throw new CareAiFailure(409, "CCPA_STALE_CONTEXT");
        }
        if (!"OPEN".equals(cycle.get("state")) || !cycle.get("history_epoch").equals(cycle.get("reconciled_epoch"))) {
            throw new CareAiFailure(422, "CCPA_NEEDS_INPUT");
        }
        requireCycleWindow(request, cycle);
        var view = CarePlanDocuments.object().put("profileRevisionId", profile.get("id").toString())
                .put("profileHash", profile.get("snapshot_hash").toString()).put("cycleId", cycle.get("id").toString())
                .put("cycleVersion", cycle.get("version").toString())
                .put("historyEpoch", cycle.get("history_epoch").toString());
        view.set("request", request.deepCopy());
        view.set("profile", CarePlanRepository.json(profile, "snapshot"));
        var ledger = (ObjectNode) new CarePlanReadModels(store, rules, clock).ledger(zone);
        ledger.remove("capturedAt"); // This digest identifies facts, not the time at which they were re-read.
        view.set("ledger", ledger);
        var readings = new CareAiContextRepository(store);
        var observedAsOf = clock.instant();
        view.set("observations", readings.telemetry(zone, observedAsOf));
        view.set("history", readings.history(zone));
        var prior = CareCommandCodec.JSON.createArrayNode();
        for (var row : store.reserved((UUID) cycle.get("id"))) {
            prior.add(CareAiContextRepository.scheduledEvent(CarePlanRepository.json(row, "approved_payload"),
                    row.get("scheduled_date").toString()));
        }
        for (var row : store.effectiveExecutions((UUID) cycle.get("id"))) {
            var taskRow = store.task((UUID) row.get("task_id"), zone, false);
            prior.add(
                    CareAiContextRepository.effectiveEvent(CarePlanRepository.json(taskRow, "approved_payload"), row));
        }
        view.set("priorEvents", prior);
        // No adapter currently establishes a calibrated field measurement. Raw mg/kg is never such a fact.
        view.set("inputFacts", CareCommandCodec.JSON.createArrayNode());
        boolean numeric = false;
        for (var kind : request.get("requestedKinds")) {
            numeric |= "FERTILIZE".equals(kind.asString());
        }
        if (numeric) {
            LocalDate start = CareValue.date(request, "windowStart");
            LocalDate end = CareValue.date(request, "windowEnd");
            var applicable = new ArrayList<Map<String, Object>>();
            var candidates = readings.envelopes();
            if (candidates.size() > 1000) {
                throw new CareAiFailure(422, "CCPA_NEEDS_INPUT");
            }
            var document = CarePlanRepository.json(cycle, "document");
            for (var row : candidates) {
                if (document.hasNonNull("ruleRevisionId")
                        && !row.get("id").toString().equals(document.get("ruleRevisionId").asString())) {
                    continue;
                }
                if (!CareEnvelopeValidator.variable(CarePlanRepository.json(row, "artifact"))) {
                    continue;
                }
                try {
                    if (read) {
                        rules.requireRead((UUID) row.get("id"), view.get("profile"), start);
                        rules.requireRead((UUID) row.get("id"), view.get("profile"), end);
                    } else {
                        rules.require((UUID) row.get("id"), view.get("profile"), start);
                        rules.require((UUID) row.get("id"), view.get("profile"), end);
                    }
                    applicable.add(row);
                } catch (CarePlanFailure inapplicable) {
                    // A rejected rule is not a fallback recipe.
                }
            }
            if (applicable.size() != 1) {
                throw new CareAiFailure(422, applicable.isEmpty() ? "CCPA_NO_APPROVED_ENVELOPE" : "CCPA_NEEDS_INPUT");
            }
            var selected = applicable.get(0);
            view.put("envelopeId", selected.get("id").toString()).put("envelopeHash",
                    selected.get("artifact_hash").toString());
            view.set("envelope", CarePlanRepository.json(selected, "artifact"));
            if (!view.get("envelope").get("requiredInputs").isEmpty()) {
                throw new CareAiFailure(422, "CCPA_NEEDS_INPUT");
            }
        } else {
            view.putNull("envelopeId");
            view.putNull("envelopeHash");
            view.putNull("envelope");
        }
        view.put("observationQuality", "DESCRIPTIVE_ONLY_NOT_CALIBRATED_FIELD_FACTS");
        new CareAiContextFreshness(store).capture(zone, view, observedAsOf);
        return view;
    }

    public void requireFresh(long zone, JsonNode original, JsonNode fresh) {
        new CareAiContextFreshness(store).requireFresh(zone, original, fresh, clock.instant());
    }

    public static String weatherHash(JsonNode weather) {
        var stable = weather.deepCopy();
        if (stable.has("summary")) {
            var summary = (ObjectNode) stable.get("summary");
            summary.remove("knownAt");
            summary.remove("freshness");
        }
        return CareAiProtocol.hash("CCP-AI-WEATHER-1", stable);
    }

    public static String factsHash(JsonNode context) {
        var copy = (ObjectNode) context.deepCopy();
        for (String key : new String[]{"sources", "capturedAt", "factsHash", "weather", "weatherAsOf",
                "weatherHash", "revalidation"}) {
            copy.remove(key);
        }
        if (copy.has("request")) {
            var request = (ObjectNode) copy.get("request");
            request.remove("objective");
            request.remove("operationId");
        }
        return CareAiProtocol.hash("CCP-AI-FACTS-1", copy);
    }
}
