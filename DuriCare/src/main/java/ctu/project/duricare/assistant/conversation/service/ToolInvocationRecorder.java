package ctu.project.duricare.assistant.conversation.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import ctu.project.duricare.assistant.dto.CarePreparationInput;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.telemetry.source.dto.SourceReadingEvidence;

/**
 * Per HTTP request, passed by trusted ToolContext. Retain only allowlisted invocation metadata and curated sensor acquisition evidence; never raw tool payloads.
 */
@Slf4j
public class ToolInvocationRecorder {
    public static final String CONTEXT_KEY = "duricare.toolRecorder";

    public enum Outcome {
        OK, DENIED, EMPTY
    }

    public record Invocation(String name, Map<String, Object> arguments, Outcome outcome) {
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<String> KEYS = List.of("zoneCode", "query", "stage", "topic", "limit", "windowHours");
    private final String requestId;
    private final List<Invocation> calls = new ArrayList<>();
    private final List<SourceReadingEvidence> acquisitions = new ArrayList<>();
    private boolean acquisitionCaptureIncomplete;
    private final Set<UUID> weatherReceipts = new LinkedHashSet<>();
    private boolean weatherCaptureIncomplete;

    public synchronized List<UUID> weatherReceiptIds() {
        return List.copyOf(weatherReceipts);
    }
    public synchronized boolean weatherCaptureIncomplete() {
        return weatherCaptureIncomplete;
    }

    public synchronized String acquisitionEvidenceJson() {
        return JSON.writeValueAsString(Map.of("schemaVersion", 1, "selectionSemantics", "SHARED_V1", "evidenceScope",
                "LATEST_SENSOR_TOOLS_ONLY", "captureIncomplete", acquisitionCaptureIncomplete, "readings",
                List.copyOf(acquisitions)));
    }

    public ToolInvocationRecorder(String requestId) {
        this.requestId = requestId;
    }

    public String requestId() {
        return requestId;
    }

    public synchronized List<Invocation> snapshot() {
        return List.copyOf(calls);
    }

    public void record(String name, String input, String output) {
        Outcome status = outcome(name, output);
        if (CarePreparationInput.TOOL_NAME.equals(name) && status == Outcome.OK
                && !CarePreparationInput.matchesOutput(input, output)) {
            status = Outcome.EMPTY;
        }
        record(name, input, status);
        if (name.equals("getSensorData") && status == Outcome.OK) {
            captureAcquisition(input, output);
        }
        if (name.equals("getWeatherEvidence") && status == Outcome.OK) {
            captureWeather(input, output);
        }
    }

    private synchronized void captureWeather(String input, String output) {
        try {
            var expected = JSON.readTree(input).path("zoneCode").asText();
            var result = JSON.readTree(output);
            if (!expected.equals(result.path("zoneCode").asText()) || !result.hasNonNull("receiptId")
                    || !result.path("receiptSha256").asText().matches("[0-9a-f]{64}") || weatherReceipts.size() >= 64) {
                weatherCaptureIncomplete = true;
                return;
            }
            weatherReceipts.add(UUID.fromString(result.path("receiptId").asText()));
        } catch (RuntimeException invalid) {
            weatherCaptureIncomplete = true;
        }
    }

    private synchronized void captureAcquisition(String input, String output) {
        try {
            var expected = JSON.readTree(input).path("zoneCode").asText();
            var result = JSON.readTree(output);
            if (!expected.equals(result.path("zoneCode").asText())) {
                acquisitionCaptureIncomplete = true;
                return;
            }
            for (String key : List.of("temperatureEvidence", "humidityEvidence", "soilMoistureEvidence")) {
                var node = result.get(key);
                if (node == null || node.isNull()) {
                    continue;
                }
                if (!expected.equals(node.path("zoneCode").asText()) || !node.hasNonNull("readingId")) {
                    acquisitionCaptureIncomplete = true;
                    continue;
                }
                if (acquisitions.size() >= 256) {
                    acquisitionCaptureIncomplete = true;
                    continue;
                }
                acquisitions.add(JSON.treeToValue(node, SourceReadingEvidence.class));
            }
        } catch (RuntimeException invalid) {
            acquisitionCaptureIncomplete = true;
        }
    }

    public synchronized void record(String name, String input, Outcome outcome) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        if (CarePreparationInput.TOOL_NAME.equals(name)) {
            CarePreparationInput.decode(input).ifPresent(value -> arguments.putAll(value.arguments()));
            calls.add(new Invocation(name, Collections.unmodifiableMap(arguments), outcome));
            log.info("AI tool invoked requestId={} name={} arguments={} outcome={}", requestId, name, arguments, outcome);
            return;
        }
        try {
            var node = JSON.readTree(input);
            for (String key : KEYS) {
                var value = node.get(key);
                if (value == null || value.isNull()) {
                    continue;
                }
                if (value.isNumber()) {
                    arguments.put(key, value.numberValue());
                } else if (value.isTextual()) {
                    String text = value.asText();
                    arguments.put(key, text.substring(0, Math.min(text.length(), key.equals("query") ? 512 : 128)));
                }
            }
        } catch (RuntimeException invalid) {
            /* No unparsed input is stored. */ }
        calls.add(new Invocation(name, Collections.unmodifiableMap(arguments), outcome));
        log.info("AI tool invoked requestId={} name={} arguments={} outcome={}", requestId, name, arguments, outcome);
    }

    static Outcome outcome(String name, String output) {
        try {
            var node = JSON.readTree(output);
            if (denied(node)) {
                return Outcome.DENIED;
            }
            if (CarePreparationInput.TOOL_NAME.equals(name)) {
                return CarePreparationInput.validOutput(node) ? Outcome.OK : Outcome.EMPTY;
            }
            if (node == null || node.isNull() || (node.isArray() && node.isEmpty())) {
                return Outcome.EMPTY;
            }
            if (name.equals("getSensorData") && absent(node, "temperature", "humidity", "soilMoisture")) {
                return Outcome.EMPTY;
            }
            if (name.equals("getSoilProfile") && Stream.of("ph", "ec", "n", "p", "k")
                    .noneMatch(key -> node.path(key).path("latest").hasNonNull("value"))) {
                return Outcome.EMPTY;
            }
            if (name.equals("getWeather")
                    && absent(node, "currentTemperature", "rainExpectedNext48h", "totalRainfallMm")) {
                return Outcome.EMPTY;
            }
            if (name.equals("getWeatherEvidence") && !node.hasNonNull("receiptId")) {
                return Outcome.EMPTY;
            }
            if (name.equals("getZoneProfile") && absent(node, "growthStage", "variety", "plantingDate")) {
                return Outcome.EMPTY;
            }
            if (name.equals("getMoistureTrend") && (node.hasNonNull("error")
                    || (node.hasNonNull("state") && node.get("state").asText().equals("INSUFFICIENT_DATA")))) {
                return Outcome.EMPTY;
            }
            return Outcome.OK;
        } catch (RuntimeException invalid) {
            return Outcome.EMPTY;
        }
    }

    private static boolean denied(JsonNode node) {
        if (node == null) {
            return false;
        }
        if (node.isObject() && node.hasNonNull("error")) {
            return CurrentUserContext.TOOL_REFUSAL.equals(node.get("error").asText());
        }
        if (node.isArray()) {
            for (var child : node) {
                if (denied(child)) {
                    return true;
                }
            }
        }
        return node.isTextual() && CurrentUserContext.TOOL_REFUSAL.equals(node.asText());
    }

    private static boolean absent(JsonNode node, String... keys) {
        return Arrays.stream(keys).noneMatch(node::hasNonNull);
    }
}
