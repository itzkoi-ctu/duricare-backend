package ctu.project.duricare.telemetry.mqtt.service;

import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;
import tools.jackson.core.StreamReadConstraints;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.telemetry.dto.SensorRequest;
import ctu.project.duricare.telemetry.mqtt.dto.MqttDecodedMessage;
import ctu.project.duricare.telemetry.mqtt.dto.MqttDecodedMessage.Refusal;
import ctu.project.duricare.telemetry.mqtt.dto.MqttDecodedMessage.Value;
import ctu.project.duricare.telemetry.mqtt.dto.MqttSoilMetric;

/** Bounded syntax first; legacy conversion and each chemistry metric have separate boundaries. */
@Component
public final class MqttPayloadDecoder {
    private static final int MAX_BYTES = 16_384;
    private static final BigDecimal MAX_VALUE = BigDecimal.valueOf(1_000_000_000L);
    private final ObjectMapper legacy = new ObjectMapper();
    private final JsonMapper strict = JsonMapper.builder(JsonFactory.builder()
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(8)
                    .maxStringLength(1024).maxNameLength(1024).maxNumberLength(128).build())
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build())
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();

    public MqttDecodedMessage decode(byte[] raw, boolean soilEnabled) {
        if (raw == null || raw.length > MAX_BYTES) {
            throw new IllegalArgumentException("MS_PAYLOAD_TOO_LARGE");
        }
        JsonNode root;
        SensorRequest old;
        try {
            var utf8 = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            root = strict.readTree(utf8.decode(ByteBuffer.wrap(raw)).toString());
            if (root == null || !root.isObject()) {
                throw new IllegalArgumentException();
            }
            unicode(root);
            var fields = legacy.createObjectNode();
            for (String key : List.of("zone", "temperature", "humidity", "soil_moisture", "timestamp")) {
                if (root.has(key)) {
                    fields.set(key, root.get(key));
                }
            }
            old = legacy.treeToValue(fields, SensorRequest.class);
        } catch (Exception invalid) {
            throw new IllegalArgumentException("MS_INVALID_JSON");
        }
        var values = new ArrayList<Value>();
        var refused = new ArrayList<Refusal>();
        if (soilEnabled) {
            JsonNode units = root.get("soil_units");
            for (var metric : MqttSoilMetric.values()) {
                JsonNode node = root.get(metric.field());
                if (node == null || node.isNull()) {
                    continue;
                }
                if (!node.isNumber()) {
                    refused.add(new Refusal(metric, "MS_VALUE_INVALID"));
                    continue;
                }
                BigDecimal number = node.decimalValue();
                double value = number.doubleValue();
                if (!Double.isFinite(value) || number.abs().compareTo(MAX_VALUE) > 0
                        || value == 0 && number.signum() != 0) {
                    refused.add(new Refusal(metric, "MS_VALUE_INVALID"));
                    continue;
                }
                JsonNode unit = units == null || !units.isObject() ? null : units.get(metric.field());
                if (unit == null || !unit.isString() || !metric.unit().equals(unit.asString())) {
                    refused.add(new Refusal(metric, "MS_UNIT_MISMATCH"));
                    continue;
                }
                values.add(new Value(metric, value == 0 ? 0 : value));
            }
        }
        return new MqttDecodedMessage(old, values, refused);
    }

    private static void unicode(JsonNode node) {
        if (node.isString()) {
            unicode(node.asString());
        } else if (node.isObject()) {
            node.properties().forEach(entry -> {
                unicode(entry.getKey());
                unicode(entry.getValue());
            });
        } else if (node.isArray()) {
            node.values().forEach(MqttPayloadDecoder::unicode);
        }
    }

    private static void unicode(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == 0) {
                throw new IllegalArgumentException();
            }
            if (Character.isHighSurrogate(c)) {
                if (++i >= value.length() || !Character.isLowSurrogate(value.charAt(i))) {
                    throw new IllegalArgumentException();
                }
            } else if (Character.isLowSurrogate(c)) {
                throw new IllegalArgumentException();
            }
        }
    }
}
