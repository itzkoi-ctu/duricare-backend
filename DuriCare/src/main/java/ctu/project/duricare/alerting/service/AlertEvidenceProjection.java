package ctu.project.duricare.alerting.service;

import java.time.Instant;
import java.util.Set;

import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.alerting.dto.AlertAcquisitionEvidenceResponse;

/** Pure, bounded public projection; malformed legacy JSON never breaks an authorized alert read. */
public final class AlertEvidenceProjection {
    private static final int MAX_CHARS = 16384;
    private static final JsonMapper JSON = JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    private static final Set<String> ENVELOPE = Set.of("schemaVersion", "selectionSemantics", "evidenceScope",
            "trigger");
    private static final Set<String> TRIGGER = Set.of("readingId", "sensorId", "zoneCode", "value", "recordAt",
            "source", "streamId", "assignmentId", "timeBasis", "identityAssurance", "dataBasis");

    private AlertEvidenceProjection() {
    }

    public static AlertAcquisitionEvidenceResponse from(String raw, String authorizedZoneCode) {
        if (raw == null || raw.isBlank() || raw.length() > MAX_CHARS || authorizedZoneCode == null) {
            return null;
        }
        try {
            JsonNode envelope = JSON.readTree(raw);
            if (!keys(envelope, ENVELOPE) || !envelope.path("schemaVersion").isIntegralNumber()
                    || !envelope.path("schemaVersion").canConvertToInt() || envelope.path("schemaVersion").asInt() != 1
                    || !"SHARED_V1".equals(text(envelope, "selectionSemantics", 24))
                    || !"TRIGGER_ONLY".equals(text(envelope, "evidenceScope", 24))) {
                return null;
            }
            JsonNode t = envelope.get("trigger");
            if (!keys(t, TRIGGER) || !authorizedZoneCode.equals(text(t, "zoneCode", 255))) {
                return null;
            }
            Long reading = id(t, "readingId", true), sensor = id(t, "sensorId", true);
            Long stream = id(t, "streamId", false), assignment = id(t, "assignmentId", false);
            if ((stream == null) != (assignment == null)) {
                return null;
            }
            JsonNode value = t.get("value");
            if (value == null || !value.isNumber() || !Double.isFinite(value.asDouble())) {
                return null;
            }
            Instant at = Instant.parse(requiredText(t, "recordAt", 64));
            String basis = text(t, "dataBasis", 32);
            if (basis != null && !Set.of("UNSPECIFIED", "SYNTHETIC_TEST", "UNVERIFIED_TELEMETRY").contains(basis)) {
                return null;
            }
            String source = text(t, "source", 24);
            if (source != null && !Set.of("MQTT", "IOTLAB").contains(source)) {
                return null;
            }
            String time = text(t, "timeBasis", 32), assurance = text(t, "identityAssurance", 32);
            // These are closed public wire enums; never return arbitrary private strings from stored JSON.
            if (time != null && !Set.of("SERVER_RECEIVED_TIME", "PROVIDER_RESULT_TIME").contains(time)) {
                return null;
            }
            if (assurance != null && !Set.of("ROUTING_ONLY", "PROVIDER_AUTH").contains(assurance)) {
                return null;
            }
            return new AlertAcquisitionEvidenceResponse(1, "TRIGGER_ONLY", reading, sensor, authorizedZoneCode,
                    value.asDouble(), at, source, stream, assignment, time, assurance, basis);
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    private static boolean keys(JsonNode node, Set<String> allowed) {
        return node != null && node.isObject() && allowed.containsAll(node.propertyNames());
    }

    private static Long id(JsonNode node, String key, boolean required) {
        var value = node.get(key);
        if (value == null || value.isNull()) {
            if (required) {
                throw new IllegalArgumentException();
            }
            return null;
        }
        if (!value.isIntegralNumber() || !value.canConvertToLong() || value.asLong() <= 0) {
            throw new IllegalArgumentException();
        }
        return value.asLong();
    }

    private static String requiredText(JsonNode node, String key, int max) {
        var value = text(node, key, max);
        if (value == null) {
            throw new IllegalArgumentException();
        }
        return value;
    }

    private static String text(JsonNode node, String key, int max) {
        var value = node.get(key);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isString()) {
            throw new IllegalArgumentException();
        }
        String s = value.asString();
        if (s.isBlank() || s.length() > max || s.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException();
        }
        return s;
    }
}
