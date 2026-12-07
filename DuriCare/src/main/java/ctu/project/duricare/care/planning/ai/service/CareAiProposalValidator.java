package ctu.project.duricare.care.planning.ai.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.care.planning.dto.Nutrients;
import ctu.project.duricare.care.planning.service.CareCommandCodec;
import ctu.project.duricare.care.planning.service.CareEnvelopeValidator;
import ctu.project.duricare.care.planning.service.CareExecutionService;
import ctu.project.duricare.care.planning.service.CarePlanDocuments;
import ctu.project.duricare.care.planning.service.CareValue;
import ctu.project.duricare.care.planning.service.FertilizerDoseCalculator;

public final class CareAiProposalValidator {
    private final Clock clock;

    public CareAiProposalValidator(Clock clock) {
        this.clock = clock;
    }

    public ObjectNode validate(JsonNode output, JsonNode context) {
        CareCommandCodec.exact(output,
                Set.of("schemaVersion", "disposition", "summary", "limitations", "missingInputs", "tasks"));
        if (!"CCP-AI-OUTPUT-1".equals(output.path("schemaVersion").asString())) {
            throw new CareAiFailure(400, "CCPA_INVALID_OUTPUT");
        }
        CareValue.text(output, "summary", 2000);
        textArray(output.get("limitations"), 20);
        textArray(output.get("missingInputs"), 20);
        CareEnvelopeValidator.boundedArray(output.get("tasks"), 20, true);
        var result = CarePlanDocuments.object();
        // Explanations remain visibly untrusted candidate data, not executable instructions in the draft.
        result.set("candidate", output.deepCopy());
        if ("NEEDS_INPUT".equals(output.path("disposition").asString())) {
            if (!output.get("tasks").isEmpty() || output.get("missingInputs").isEmpty()) {
                throw new CareAiFailure(400, "CCPA_INVALID_OUTPUT");
            }
            return result.put("disposition", "NEEDS_INPUT");
        }
        if (!"PROPOSED".equals(output.path("disposition").asString()) || output.get("tasks").isEmpty()
                || !output.get("missingInputs").isEmpty()) {
            throw new CareAiFailure(400, "CCPA_INVALID_OUTPUT");
        }
        JsonNode request = context.get("request"), profile = context.get("profile");
        var kinds = new HashSet<String>();
        request.get("requestedKinds").forEach(k -> kinds.add(k.asString()));
        var handles = new HashSet<String>();
        for (String collection : new String[]{"sources", "observations", "history"}) {
            context.get(collection).forEach(item -> handles.add(item.get("handle").asString()));
        }
        var localIds = new HashSet<String>();
        var tasks = CareCommandCodec.JSON.createArrayNode();
        var previous = new ArrayList<JsonNode>();
        context.get("priorEvents").forEach(previous::add);
        Nutrients total = Nutrients.ZERO;
        boolean numeric = false;
        for (var item : output.get("tasks")) {
            CareCommandCodec.exact(item, Set.of("localId", "kind", "title", "scheduledDate", "envelopeId",
                    "eventConstraintId", "products", "reason", "evidenceHandles", "preconditions"));
            String local = CareValue.text(item, "localId", 40);
            if (!local.matches("[a-zA-Z][a-zA-Z0-9_-]{0,39}") || !localIds.add(local)) {
                throw new CareAiFailure(400, "CCPA_INVALID_OUTPUT");
            }
            String kind = CareValue.text(item, "kind", 32);
            if (!kinds.contains(kind)) {
                throw new CareAiFailure(400, "CCPA_INVALID_OUTPUT");
            }
            CareValue.text(item, "title", 160);
            CareValue.text(item, "reason", 2000);
            textArray(item.get("preconditions"), 20);
            textArray(item.get("evidenceHandles"), 20);
            if (item.get("evidenceHandles").isEmpty()) {
                throw new CareAiFailure(400, "CCPA_INVALID_OUTPUT");
            }
            boolean sourceCited = false;
            for (var handle : item.get("evidenceHandles")) {
                if (!handles.contains(handle.asString())) {
                    throw new CareAiFailure(400, "CCPA_INVALID_OUTPUT");
                }
                sourceCited |= handle.asString().startsWith("source-");
            }
            LocalDate day = CareValue.date(item, "scheduledDate");
            if (day.isBefore(CareValue.date(request, "windowStart"))
                    || day.isAfter(CareValue.date(request, "windowEnd"))
                    || day.isBefore(LocalDate.now(clock.withZone(CareExecutionService.ZONE)))) {
                throw new CareAiFailure(422, "CCPA_VALIDATION_FAILED");
            }
            var task = CarePlanDocuments.object().put("localId", local).put("kind", kind)
                    .put("scheduledDate", day.toString()).put("title", label(kind))
                    .put("note", "AI đề xuất; cần kiểm tra hiện trường và xác nhận trước khi thực hiện.");
            if (kind.equals("FERTILIZE")) {
                numeric = true;
                if (!sourceCited || !item.get("envelopeId").equals(context.get("envelopeId"))) {
                    throw new CareAiFailure(422, "CCPA_VALIDATION_FAILED");
                }
                String constraint = CareValue.text(item, "eventConstraintId", 160);
                var normalized = new CareEnvelopeValidator().normalize(context.get("envelope"), constraint,
                        item.get("products"), CareValue.version(profile, "treeCount", false), day,
                        context.get("inputFacts"), clock.instant());
                normalized.propertyNames().forEach(field -> task.set(field, normalized.get(field)));
                task.put("ruleRevisionId", context.get("envelopeId").asString());
                long events = 0;
                for (var prior : previous) {
                    if ("FERTILIZE".equals(prior.path("kind").asString())) {
                        long spacing = Math.max(CareValue.version(task, "minimumSpacingDays", true),
                                CareValue.version(prior, "minimumSpacingDays", true));
                        if (Math.abs(ChronoUnit.DAYS.between(day, CareValue.date(prior, "scheduledDate"))) < spacing) {
                            throw new CareAiFailure(422, "CCPA_VALIDATION_FAILED");
                        }
                        if (task.get("ruleEventId").equals(prior.get("ruleEventId"))
                                && task.get("ruleRevisionId").equals(prior.get("ruleRevisionId"))) {
                            events++;
                        }
                    }
                }
                if (events >= CareValue.version(task, "maximumEvents", false)) {
                    throw new CareAiFailure(422, "CCPA_VALIDATION_FAILED");
                }
                previous.add(task);
                total = total.plus(CarePlanDocuments.nutrients(task.get("reservation")));
            } else {
                if (!item.get("envelopeId").isNull() || !item.get("eventConstraintId").isNull()
                        || !item.get("products").isArray() || !item.get("products").isEmpty()) {
                    throw new CareAiFailure(400, "CCPA_INVALID_OUTPUT");
                }
                task.putNull("ruleEventId");
                task.set("reservation", CarePlanDocuments.nutrients(Nutrients.ZERO));
            }
            tasks.add(task);
        }
        if (numeric) {
            JsonNode ledger = context.get("ledger");
            if (!"COMPLETE".equals(ledger.path("status").asString())) {
                throw new CareAiFailure(422, "CCPA_NEEDS_INPUT");
            }
            Nutrients ceiling = CarePlanDocuments.nutrients(context.get("envelope").get("ceilingPerTree"))
                    .times(new BigDecimal(profile.get("treeCount").asString()));
            new FertilizerDoseCalculator().requireBudget(CarePlanDocuments.nutrients(ledger.get("completedTotal")),
                    CarePlanDocuments.nutrients(ledger.get("reservedTotal")), total, ceiling);
        }
        var draft = CarePlanDocuments.object().put("numeric", numeric).put("title", "Kế hoạch chăm sóc do AI đề xuất")
                .put("windowStart", request.get("windowStart").asString())
                .put("windowEnd", request.get("windowEnd").asString());
        draft.set("tasks", tasks);
        draft.set("reservationTotal", CarePlanDocuments.nutrients(total));
        result.set("normalizedDraft", draft);
        return result.put("disposition", "VALIDATED_DRAFT");
    }

    private static void textArray(JsonNode node, int maximum) {
        CareEnvelopeValidator.boundedArray(node, maximum, true);
        for (var text : node) {
            if (!text.isString()) {
                throw new CareAiFailure(400, "CCPA_INVALID_OUTPUT");
            }
            CareValue.text(text.asString(), "text", 1000);
        }
    }

    private static String label(String kind) {
        return switch (kind) {
            case "FERTILIZE" -> "Bón phân theo đề xuất đã kiểm tra";
            case "IRRIGATION_CHECK" -> "Kiểm tra độ ẩm và điều kiện tưới";
            case "INSPECT" -> "Kiểm tra tình trạng cây";
            default -> "Kiểm tra chăm sóc thủ công";
        };
    }
}
