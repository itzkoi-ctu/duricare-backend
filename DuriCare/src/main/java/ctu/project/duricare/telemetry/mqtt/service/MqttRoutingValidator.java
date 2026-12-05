package ctu.project.duricare.telemetry.mqtt.service;

import org.eclipse.paho.client.mqttv3.MqttTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import ctu.project.duricare.telemetry.dto.SensorType;
import org.springframework.stereotype.Component;

/**
 * Routing only: broker authentication and per-device publish ACLs remain required.
 */
@Component
public class MqttRoutingValidator {
    private final String topicFilter;
    private final MqttSoilPolicy soil;

    public enum Rejection {
        MALFORMED_TOPIC, TOPIC_OUTSIDE_FILTER, INVALID_PAYLOAD_ZONE, TOPIC_ZONE_MISMATCH
    }

    public MqttRoutingValidator(String topicFilter) {
        this(topicFilter, (MqttSoilPolicy) null);
    }

    @Autowired
    public MqttRoutingValidator(@Value("${mqtt.topic-filter:durian/+/sensors}") String topicFilter,
            org.springframework.beans.factory.ObjectProvider<MqttSoilPolicy> soil) {
        this(topicFilter, soil.getIfAvailable());
    }

    public MqttRoutingValidator(String topicFilter, MqttSoilPolicy soil) {
        this.soil = soil;
        // The firmware contract is namespace/zone/message-kind. Only the zone may vary.
        // A broader filter cannot establish which topic level is the destination zone.
        try {
            if (topicFilter == null || unsafeCharacters(topicFilter)) {
                throw new IllegalArgumentException();
            }
            MqttTopic.validate(topicFilter, true);
            String[] levels = topicFilter.split("/", -1);
            if (levels.length != 3 || !literal(levels[0]) || !literal(levels[2])
                    || !("+".equals(levels[1]) || literal(levels[1]))) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("MQTT_ROUTING_CONTRACT_UNSUPPORTED: topic filter must be "
                    + "literal-namespace/zone-or-+/literal-message-kind; review other formats before connecting");
        }
        this.topicFilter = topicFilter;
    }

    /**
     * Null means accepted. Returned reasons contain no topic, payload or exception text.
     */
    public Rejection rejection(String topic, String payloadZone) {
        if (topic == null || unsafeCharacters(topic)) {
            return Rejection.MALFORMED_TOPIC;
        }
        try {
            MqttTopic.validate(topic, false);
        } catch (IllegalArgumentException invalid) {
            return Rejection.MALFORMED_TOPIC;
        }
        String[] levels = topic.split("/", -1);
        if (levels.length != 3 || !literal(levels[0]) || !literal(levels[1]) || !literal(levels[2])) {
            return Rejection.MALFORMED_TOPIC;
        }
        if (!MqttTopic.isMatched(topicFilter, topic)) {
            return Rejection.TOPIC_OUTSIDE_FILTER;
        }
        if (!literal(payloadZone)) {
            return Rejection.INVALID_PAYLOAD_ZONE;
        }
        return levels[1].equals(payloadZone) ? null : Rejection.TOPIC_ZONE_MISMATCH;
    }

    /** Validated subscription grammar only; no credentials or connectivity claim. */
    public String topicFilter() {
        return topicFilter;
    }

    public boolean supports(SensorType type) {
        return soil == null ? type == SensorType.TEMPERATURE || type == SensorType.HUMIDITY
                || type == SensorType.SOIL_MOISTURE : soil.supports(type);
    }

    public boolean soilEnabled() { return soil != null && soil.enabled(); }
    public boolean soilReady() { return soil != null && soil.ready(); }
    public boolean expanded() { return soil != null && soil.expanded(); }
    public String basis(long stream) { return soil == null ? "UNSPECIFIED" : soil.basis(stream); }

    public void admitSoil(long stream, long sensor, String topic) {
        if (soil == null) {
            throw new ctu.project.duricare.telemetry.mqtt.exception.MqttSoilFailure(503, "MS_DISABLED");
        }
        soil.admission(stream, sensor, topic);
    }

    private static boolean literal(String value) {
        return value != null && !value.isBlank() && !unsafeCharacters(value) && value.indexOf('/') < 0
                && value.indexOf('+') < 0 && value.indexOf('#') < 0;
    }

    private static boolean unsafeCharacters(String value) {
        return value.codePoints().anyMatch(c -> Character.isISOControl(c) || c >= 0xD800 && c <= 0xDFFF);
    }
}
