package ctu.project.DuriCare.agent.conversation;

import tools.jackson.databind.*;

import java.util.*;

import lombok.extern.slf4j.Slf4j;

/**
 * Per HTTP request, passed by trusted ToolContext. Never retain tool payloads.
 */
@Slf4j
public class ToolInvocationRecorder {
    public static final String CONTEXT_KEY = "duricare.toolRecorder";

    public enum Outcome {OK, DENIED, EMPTY}

    public record Invocation(String name, Map<String, Object> arguments, Outcome outcome) {
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<String> KEYS = List.of("zoneCode", "query", "stage", "topic", "limit", "windowHours");
    private final String requestId;
    private final List<Invocation> calls = new ArrayList<>();

    public ToolInvocationRecorder(String requestId) {
        this.requestId = requestId;
    }

    public synchronized List<Invocation> snapshot() {
        return List.copyOf(calls);
    }

    public void record(String name, String input, String output) {
        record(name, input, outcome(name, output));
    }

    public synchronized void record(String name, String input, Outcome outcome) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        try {
            var node = JSON.readTree(input);
            for (String key : KEYS) {
                var value = node.get(key);
                if (value == null || value.isNull()) continue;
                if (value.isNumber()) arguments.put(key, value.numberValue());
                else if (value.isTextual()) {
                    String text = value.asText();
                    arguments.put(key, text.substring(0, Math.min(text.length(), key.equals("query") ? 512 : 128)));
                }
            }
        } catch (RuntimeException invalid) { /* No unparsed input is stored. */ }
        calls.add(new Invocation(name, Collections.unmodifiableMap(arguments), outcome));
        log.info("AI tool invoked requestId={} name={} arguments={} outcome={}", requestId, name, arguments, outcome);
    }

    static Outcome outcome(String name, String output) {
        try {
            var node = JSON.readTree(output);
            if (denied(node)) return Outcome.DENIED;
            if (node == null || node.isNull() || (node.isArray() && node.isEmpty())) return Outcome.EMPTY;
            if (name.equals("getSensorData") && absent(node, "temperature", "humidity", "soilMoisture"))
                return Outcome.EMPTY;
            if (name.equals("getSoilProfile") && java.util.stream.Stream.of("ph", "ec", "n", "p", "k")
                    .noneMatch(key -> node.path(key).path("latest").hasNonNull("value"))) return Outcome.EMPTY;
            if (name.equals("getWeather") && absent(node, "currentTemperature", "rainExpectedNext48h", "totalRainfallMm"))
                return Outcome.EMPTY;
            if (name.equals("getZoneProfile") && absent(node, "growthStage", "variety", "plantingDate"))
                return Outcome.EMPTY;
            if (name.equals("getMoistureTrend") && (node.hasNonNull("error") || (node.hasNonNull("state")
                    && node.get("state").asText().equals("INSUFFICIENT_DATA")))) return Outcome.EMPTY;
            return Outcome.OK;
        } catch (RuntimeException invalid) {
            return Outcome.EMPTY;
        }
    }

    private static boolean denied(JsonNode node) {
        if (node == null) return false;
        if (node.isObject() && node.hasNonNull("error"))
            return ctu.project.DuriCare.auth.CurrentUserContext.TOOL_REFUSAL.equals(node.get("error").asText());
        if (node.isArray()) for (var child : node) if (denied(child)) return true;
        return node.isTextual() && ctu.project.DuriCare.auth.CurrentUserContext.TOOL_REFUSAL.equals(node.asText());
    }

    private static boolean absent(JsonNode node, String... keys) {
        return Arrays.stream(keys).noneMatch(node::hasNonNull);
    }
}
