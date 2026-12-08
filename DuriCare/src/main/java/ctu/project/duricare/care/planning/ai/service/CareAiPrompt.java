package ctu.project.duricare.care.planning.ai.service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.care.planning.service.CareCommandCodec;
import ctu.project.duricare.care.planning.service.CareExecutionService;
import ctu.project.duricare.care.planning.service.CarePlanDocuments;
import ctu.project.duricare.care.planning.service.CareValue;

/** Trusted transport-only binding. It does not mutate persisted context, facts hashes or source authorization. */
public final class CareAiPrompt {
    private static final Set<String> CHECK_KINDS = Set.of("INSPECT", "IRRIGATION_CHECK", "OTHER");

    private CareAiPrompt() {
    }

    public static String system(JsonNode context) {
        var binding = binding(context);
        String prompt = CareAiProtocol.SYSTEM + "\nServer-generated binding: " + binding;
        if (prompt.getBytes(StandardCharsets.UTF_8).length > 16384) {
            throw new CareAiFailure(422, "CCPA_NEEDS_INPUT");
        }
        return prompt;
    }

    public static ObjectNode binding(JsonNode context) {
        var handles = CareAiEvidenceIndex.handles(context);
        var allowed = CareCommandCodec.JSON.createArrayNode();
        handles.forEach(allowed::add);
        var binding = CarePlanDocuments.object();
        binding.set("allowedEvidenceHandles", allowed);
        binding.set("formatExample", example(context, handles));
        return binding;
    }

    private static ObjectNode example(JsonNode context, Set<String> handles) {
        var request = context.get("request");
        if (request == null || !request.isObject() || !request.path("requestedKinds").isArray()) {
            throw new CareAiFailure(422, "CCPA_NEEDS_INPUT");
        }
        String kind = null;
        for (var selected : request.get("requestedKinds")) {
            if (selected.isString() && CHECK_KINDS.contains(selected.asString())) {
                kind = selected.asString();
                break;
            }
        }
        var result = CarePlanDocuments.object().put("schemaVersion", "CCP-AI-OUTPUT-1")
                .put("summary", "Format example only; derive the actual proposal from the supplied evidence.");
        result.set("limitations", CareCommandCodec.JSON.createArrayNode().add("Human field review is required."));
        var missing = CareCommandCodec.JSON.createArrayNode();
        var tasks = CareCommandCodec.JSON.createArrayNode();
        result.set("missingInputs", missing);
        result.set("tasks", tasks);
        if (handles.isEmpty() || kind == null) {
            missing.add("Applicable evidence or reviewed conditions for the requested task.");
            return result.put("disposition", "NEEDS_INPUT");
        }
        LocalDate day = CareValue.date(request, "windowStart");
        if (context.hasNonNull("capturedAt")) {
            LocalDate capturedDay = Instant.parse(context.get("capturedAt").asString())
                    .atZone(CareExecutionService.ZONE).toLocalDate();
            if (capturedDay.isAfter(day)) {
                day = capturedDay;
            }
        }
        if (day.isAfter(CareValue.date(request, "windowEnd"))) {
            missing.add("A current authorized request window.");
            return result.put("disposition", "NEEDS_INPUT");
        }
        var task = CarePlanDocuments.object().put("localId", "check_1").put("kind", kind)
                .put("title", "Inspect field conditions").put("scheduledDate", day.toString())
                .put("reason", "Review the supplied evidence and its limitations before deciding.");
        task.putNull("envelopeId");
        task.putNull("eventConstraintId");
        task.set("products", CareCommandCodec.JSON.createArrayNode());
        task.set("evidenceHandles", CareCommandCodec.JSON.createArrayNode().add(handles.iterator().next()));
        task.set("preconditions", CareCommandCodec.JSON.createArrayNode().add("Check actual field conditions."));
        tasks.add(task);
        return result.put("disposition", "PROPOSED");
    }
}
