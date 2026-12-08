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

import ctu.project.duricare.care.planning.ai.service.CareAiOutputDiagnostic.Field;
import ctu.project.duricare.care.planning.ai.service.CareAiOutputDiagnostic.Reason;
import ctu.project.duricare.care.planning.dto.Nutrients;
import ctu.project.duricare.care.planning.exception.CarePlanFailure;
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
        exact(output, Field.DOCUMENT, -1,
                Set.of("schemaVersion", "disposition", "summary", "limitations", "missingInputs", "tasks"));
        if (!"CCP-AI-OUTPUT-1".equals(output.path("schemaVersion").asString())) {
            throw CareAiOutputDiagnostic.invalid(Reason.SCHEMA_VERSION, Field.SCHEMA_VERSION, -1);
        }
        text(output, "summary", 2000, Field.SUMMARY, -1);
        textArray(output.get("limitations"), 20, Field.LIMITATIONS, -1);
        textArray(output.get("missingInputs"), 20, Field.MISSING_INPUTS, -1);
        array(output.get("tasks"), 20, Field.TASKS, -1);
        var result = CarePlanDocuments.object();
        // Explanations remain visibly untrusted candidate data, not executable instructions in the draft.
        result.set("candidate", output.deepCopy());
        if ("NEEDS_INPUT".equals(output.path("disposition").asString())) {
            if (!output.get("tasks").isEmpty() || output.get("missingInputs").isEmpty()) {
                throw CareAiOutputDiagnostic.invalid(Reason.DISPOSITION, Field.DISPOSITION, -1);
            }
            return result.put("disposition", "NEEDS_INPUT");
        }
        if (!"PROPOSED".equals(output.path("disposition").asString()) || output.get("tasks").isEmpty()
                || !output.get("missingInputs").isEmpty()) {
            throw CareAiOutputDiagnostic.invalid(Reason.DISPOSITION, Field.DISPOSITION, -1);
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
        int taskIndex = -1;
        for (var item : output.get("tasks")) {
            taskIndex++;
            exact(item, Field.TASK, taskIndex, Set.of("localId", "kind", "title", "scheduledDate", "envelopeId",
                    "eventConstraintId", "products", "reason", "evidenceHandles", "preconditions"));
            String local = text(item, "localId", 40, Field.LOCAL_ID, taskIndex);
            if (!local.matches("[a-zA-Z][a-zA-Z0-9_-]{0,39}") || !localIds.add(local)) {
                throw CareAiOutputDiagnostic.invalid(Reason.TASK_ID, Field.LOCAL_ID, taskIndex);
            }
            String kind = text(item, "kind", 32, Field.KIND, taskIndex);
            if (!kinds.contains(kind)) {
                throw CareAiOutputDiagnostic.invalid(Reason.REQUESTED_KIND, Field.KIND, taskIndex);
            }
            text(item, "title", 160, Field.TITLE, taskIndex);
            text(item, "reason", 2000, Field.REASON, taskIndex);
            textArray(item.get("preconditions"), 20, Field.PRECONDITIONS, taskIndex);
            textArray(item.get("evidenceHandles"), 20, Field.EVIDENCE_HANDLES, taskIndex);
            if (item.get("evidenceHandles").isEmpty()) {
                throw CareAiOutputDiagnostic.invalid(Reason.EVIDENCE_EMPTY, Field.EVIDENCE_HANDLES, taskIndex);
            }
            boolean sourceCited = false;
            for (var handle : item.get("evidenceHandles")) {
                if (!handles.contains(handle.asString())) {
                    throw CareAiOutputDiagnostic.invalid(Reason.EVIDENCE_UNKNOWN, Field.EVIDENCE_HANDLES, taskIndex);
                }
                sourceCited |= handle.asString().startsWith("source-");
            }
            LocalDate day;
            try {
                day = CareValue.date(item, "scheduledDate");
            } catch (CarePlanFailure invalid) {
                throw CareAiOutputDiagnostic.preserve(invalid.status(), invalid.getMessage(), Reason.FIELD_VALUE,
                        Field.SCHEDULED_DATE, taskIndex);
            }
            if (day.isBefore(CareValue.date(request, "windowStart"))
                    || day.isAfter(CareValue.date(request, "windowEnd"))
                    || day.isBefore(LocalDate.now(clock.withZone(CareExecutionService.ZONE)))) {
                throw CareAiOutputDiagnostic.preserve(422, "CCPA_VALIDATION_FAILED", Reason.DATE_WINDOW,
                        Field.SCHEDULED_DATE, taskIndex);
            }
            var task = CarePlanDocuments.object().put("localId", local).put("kind", kind)
                    .put("scheduledDate", day.toString()).put("title", label(kind))
                    .put("note", "AI đề xuất; cần kiểm tra hiện trường và xác nhận trước khi thực hiện.");
            if (kind.equals("FERTILIZE")) {
                numeric = true;
                if (!sourceCited || !item.get("envelopeId").equals(context.get("envelopeId"))) {
                    throw new CareAiFailure(422, "CCPA_VALIDATION_FAILED");
                }
                String constraint = text(item, "eventConstraintId", 160, Field.EVENT_CONSTRAINT_ID, taskIndex);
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
                    throw CareAiOutputDiagnostic.invalid(Reason.NONNUMERIC_FIELDS, Field.TASK, taskIndex);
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

    private static void exact(JsonNode node, Field field, int taskIndex, Set<String> keys) {
        try {
            CareCommandCodec.exact(node, keys);
        } catch (CarePlanFailure invalid) {
            throw CareAiOutputDiagnostic.preserve(invalid.status(), invalid.getMessage(), Reason.OBJECT_FIELDS,
                    field, taskIndex);
        }
    }

    private static String text(JsonNode node, String key, int maximum, Field field, int taskIndex) {
        try {
            return CareValue.text(node, key, maximum);
        } catch (CarePlanFailure invalid) {
            throw CareAiOutputDiagnostic.preserve(invalid.status(), invalid.getMessage(), Reason.FIELD_VALUE,
                    field, taskIndex);
        }
    }

    private static void array(JsonNode node, int maximum, Field field, int taskIndex) {
        try {
            CareEnvelopeValidator.boundedArray(node, maximum, true);
        } catch (CarePlanFailure invalid) {
            throw CareAiOutputDiagnostic.preserve(invalid.status(), invalid.getMessage(), Reason.ARRAY_SHAPE,
                    field, taskIndex);
        }
    }

    private static void textArray(JsonNode node, int maximum, Field field, int taskIndex) {
        array(node, maximum, field, taskIndex);
        for (var text : node) {
            if (!text.isString()) {
                throw CareAiOutputDiagnostic.invalid(Reason.SCALAR_TYPE, field, taskIndex);
            }
            try {
                CareValue.text(text.asString(), "text", 1000);
            } catch (CarePlanFailure invalid) {
                throw CareAiOutputDiagnostic.preserve(invalid.status(), invalid.getMessage(), Reason.FIELD_VALUE,
                        field, taskIndex);
            }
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
