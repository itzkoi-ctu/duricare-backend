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
        var handles = CareAiEvidenceIndex.handles(context);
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
                if (!sourceCited) {
                    throw CareAiOutputDiagnostic.preserve(422, "CCPA_VALIDATION_FAILED",
                            Reason.FERTILIZER_SOURCE_REQUIRED, Field.EVIDENCE_HANDLES, taskIndex);
                }
                if (!item.get("envelopeId").equals(context.get("envelopeId"))) {
                    throw CareAiOutputDiagnostic.preserve(422, "CCPA_VALIDATION_FAILED",
                            Reason.FERTILIZER_ENVELOPE_MISMATCH, Field.ENVELOPE_ID, taskIndex);
                }
                String constraint = text(item, "eventConstraintId", 160, Field.EVENT_CONSTRAINT_ID, taskIndex);
                long treeCount = CareValue.version(profile, "treeCount", false);
                ObjectNode normalized;
                try {
                    normalized = new CareEnvelopeValidator().normalize(context.get("envelope"), constraint,
                            item.get("products"), treeCount, day, context.get("inputFacts"), clock.instant());
                } catch (CarePlanFailure failure) {
                    throw fertilizerDiagnostic(failure, taskIndex);
                }
                normalized.propertyNames().forEach(field -> task.set(field, normalized.get(field)));
                task.put("ruleRevisionId", context.get("envelopeId").asString());
                long events = 0;
                for (var prior : previous) {
                    if ("FERTILIZE".equals(prior.path("kind").asString())) {
                        long spacing = Math.max(CareValue.version(task, "minimumSpacingDays", true),
                                CareValue.version(prior, "minimumSpacingDays", true));
                        if (Math.abs(ChronoUnit.DAYS.between(day, CareValue.date(prior, "scheduledDate"))) < spacing) {
                            throw CareAiOutputDiagnostic.preserve(422, "CCPA_VALIDATION_FAILED",
                                    Reason.FERTILIZER_MINIMUM_SPACING, Field.SCHEDULED_DATE, taskIndex);
                        }
                        if (task.get("ruleEventId").equals(prior.get("ruleEventId"))
                                && task.get("ruleRevisionId").equals(prior.get("ruleRevisionId"))) {
                            events++;
                        }
                    }
                }
                if (events >= CareValue.version(task, "maximumEvents", false)) {
                    throw CareAiOutputDiagnostic.preserve(422, "CCPA_VALIDATION_FAILED",
                            Reason.FERTILIZER_MAXIMUM_EVENTS, Field.EVENT_CONSTRAINT_ID, taskIndex);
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
                throw CareAiOutputDiagnostic.preserve(422, "CCPA_NEEDS_INPUT",
                        Reason.FERTILIZER_LEDGER_INCOMPLETE, Field.LEDGER, -1);
            }
            Nutrients ceiling = CarePlanDocuments.nutrients(context.get("envelope").get("ceilingPerTree"))
                    .times(new BigDecimal(profile.get("treeCount").asString()));
            Nutrients completed = CarePlanDocuments.nutrients(ledger.get("completedTotal"));
            Nutrients reserved = CarePlanDocuments.nutrients(ledger.get("reservedTotal"));
            try {
                new FertilizerDoseCalculator().requireBudget(completed, reserved, total, ceiling);
            } catch (CarePlanFailure failure) {
                throw CareAiOutputDiagnostic.preserve(failure.status(), failure.getMessage(),
                        Reason.FERTILIZER_CYCLE_BUDGET, Field.LEDGER, -1);
            }
        }
        var draft = CarePlanDocuments.object().put("numeric", numeric).put("title", "Kế hoạch chăm sóc do AI đề xuất")
                .put("windowStart", request.get("windowStart").asString())
                .put("windowEnd", request.get("windowEnd").asString());
        draft.set("tasks", tasks);
        draft.set("reservationTotal", CarePlanDocuments.nutrients(total));
        result.set("normalizedDraft", draft);
        return result.put("disposition", "VALIDATED_DRAFT");
    }

    private static CareAiFailure fertilizerDiagnostic(CarePlanFailure failure, int taskIndex) {
        if (failure.validationReason() != null) {
            return switch (failure.validationReason()) {
                case REQUIRED_INPUT -> diagnostic(failure, Reason.FERTILIZER_INPUT_REQUIRED, Field.INPUT_FACTS, taskIndex);
                case EVENT_CONSTRAINT_LOOKUP -> diagnostic(failure, Reason.FERTILIZER_EVENT_CONSTRAINT,
                        Field.EVENT_CONSTRAINT_ID, taskIndex);
                case PRODUCT_LOOKUP -> diagnostic(failure, Reason.FERTILIZER_PRODUCT_LOOKUP, Field.PRODUCT_ID, taskIndex);
                case PRODUCT_DOSE -> diagnostic(failure, Reason.FERTILIZER_PRODUCT_DOSE, Field.GRAMS_PER_TREE, taskIndex);
                case PRODUCT_MIXTURE -> diagnostic(failure, Reason.FERTILIZER_PRODUCT_MIXTURE, Field.PRODUCTS, taskIndex);
                case EVENT_NUTRIENTS -> diagnostic(failure, Reason.FERTILIZER_EVENT_NUTRIENTS, Field.PRODUCTS, taskIndex);
            };
        }
        return switch (failure.getMessage()) {
            case "CCP_RULE_NOT_APPLICABLE" -> diagnostic(failure, Reason.FERTILIZER_EVENT_WINDOW,
                    Field.SCHEDULED_DATE, taskIndex);
            case "CCPA_NO_APPROVED_ENVELOPE" -> diagnostic(failure, Reason.FERTILIZER_ENVELOPE_INVALID,
                    Field.ENVELOPE_ID, taskIndex);
            default -> diagnostic(failure, Reason.FIELD_VALUE,
                    failure.field() == null ? Field.TASK : Field.fromKey(failure.field()), taskIndex);
        };
    }

    private static CareAiFailure diagnostic(CarePlanFailure failure, Reason reason, Field field, int taskIndex) {
        return CareAiOutputDiagnostic.preserve(failure.status(), failure.getMessage(), reason, field, taskIndex);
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
