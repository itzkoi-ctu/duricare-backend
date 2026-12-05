package ctu.project.duricare.telemetry.provision.dto;

import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import tools.jackson.core.StreamReadConstraints;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.telemetry.mqtt.exception.MqttSoilFailure;

public record SensorProvisionRequest(String unit, String reason) {
    private static final JsonMapper JSON = JsonMapper.builder(JsonFactory.builder()
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(4).maxStringLength(1024).build())
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build())
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

    public static SensorProvisionRequest parse(byte[] raw) {
        if (raw == null || raw.length > 4096) {
            throw MqttSoilFailure.invalid("$request");
        }
        try {
            var utf8 = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            var root = JSON.readTree(utf8.decode(ByteBuffer.wrap(raw)).toString());
            if (root == null || !root.isObject() || !Set.copyOf(root.propertyNames()).equals(Set.of("unit", "reason"))
                    || !root.get("unit").isString() || !root.get("reason").isString()) {
                throw MqttSoilFailure.invalid("$request");
            }
            String reason = root.get("reason").asString().strip();
            if (reason.isEmpty() || reason.length() > 1000) {
                throw MqttSoilFailure.invalid("reason");
            }
            for (int i = 0; i < reason.length(); i++) {
                char c = reason.charAt(i);
                if (c == 0 || Character.isISOControl(c) && c != '\n' && c != '\t') {
                    throw MqttSoilFailure.invalid("reason");
                }
                if (Character.isHighSurrogate(c)) {
                    if (++i >= reason.length() || !Character.isLowSurrogate(reason.charAt(i))) {
                        throw MqttSoilFailure.invalid("reason");
                    }
                } else if (Character.isLowSurrogate(c)) {
                    throw MqttSoilFailure.invalid("reason");
                }
            }
            return new SensorProvisionRequest(root.get("unit").asString(), reason);
        } catch (MqttSoilFailure invalid) {
            throw invalid;
        } catch (Exception invalid) {
            throw MqttSoilFailure.invalid("$request");
        }
    }
}
