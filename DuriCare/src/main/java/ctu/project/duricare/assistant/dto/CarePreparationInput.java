package ctu.project.duricare.assistant.dto;

import java.math.BigInteger;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Strict, bounded wire decoding before Spring AI may coerce model arguments. */
public record CarePreparationInput(Integer windowDays) {
    public static final String TOOL_NAME = "prepareCarePlan";
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

    public CarePreparationInput {
        CareAction.openPlanner(windowDays);
    }

    public Map<String, Object> arguments() {
        return windowDays == null ? Map.of() : Map.of("windowDays", windowDays);
    }

    public static Optional<CarePreparationInput> decode(String input) {
        try {
            if (input == null || input.length() > 1024) {
                return Optional.empty();
            }
            JsonNode node = JSON.readTree(input);
            if (node == null || !node.isObject() || node.size() > 1
                    || node.propertyNames().stream().anyMatch(key -> !key.equals("windowDays"))) {
                return Optional.empty();
            }
            return days(node.get("windowDays"));
        } catch (RuntimeException invalid) {
            return Optional.empty();
        }
    }

    public static Optional<CarePreparationInput> fromArguments(Map<String, Object> arguments) {
        if (arguments == null || arguments.size() > 1
                || arguments.keySet().stream().anyMatch(key -> !"windowDays".equals(key))) {
            return Optional.empty();
        }
        Object value = arguments.get("windowDays");
        if (value == null) {
            return Optional.of(new CarePreparationInput(null));
        }
        if (!(value instanceof Integer || value instanceof Long || value instanceof Short || value instanceof Byte
                || value instanceof BigInteger)) {
            return Optional.empty();
        }
        try {
            return Optional.of(new CarePreparationInput(new BigInteger(value.toString()).intValueExact()));
        } catch (RuntimeException invalid) {
            return Optional.empty();
        }
    }

    public static boolean validOutput(JsonNode output) {
        return outputDays(output).isPresent();
    }

    public static boolean matchesOutput(String input, String output) {
        try {
            if (output == null || output.length() > 1024) {
                return false;
            }
            var expected = decode(input);
            var actual = outputDays(JSON.readTree(output));
            return expected.isPresent() && expected.equals(actual);
        } catch (RuntimeException invalid) {
            return false;
        }
    }

    private static Optional<CarePreparationInput> outputDays(JsonNode output) {
        if (output == null || !output.isObject() || output.size() != 2 || !output.has("error")
                || !output.get("error").isNull() || !output.has("careActions")) {
            return Optional.empty();
        }
        var actions = output.get("careActions");
        if (!actions.isArray() || actions.size() != 1) {
            return Optional.empty();
        }
        var action = actions.get(0);
        if (!action.isObject() || action.size() != 3
                || !Set.copyOf(action.propertyNames()).equals(Set.of("schemaVersion", "kind", "windowDays"))
                || !CareAction.SCHEMA_VERSION.equals(action.path("schemaVersion").asText())
                || !CareAction.OPEN_CARE_PLANNER.equals(action.path("kind").asText())) {
            return Optional.empty();
        }
        return days(action.get("windowDays"));
    }

    private static Optional<CarePreparationInput> days(JsonNode value) {
        if (value == null || value.isNull()) {
            return Optional.of(new CarePreparationInput(null));
        }
        if (!value.isIntegralNumber() || !value.canConvertToInt()) {
            return Optional.empty();
        }
        try {
            return Optional.of(new CarePreparationInput(value.intValue()));
        } catch (IllegalArgumentException invalid) {
            return Optional.empty();
        }
    }
}
