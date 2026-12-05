package ctu.project.duricare.telemetry.mqtt;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;

import ctu.project.duricare.telemetry.mqtt.service.MqttRoutingValidator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.filter;

class MqttRoutingValidatorTest {
    final MqttRoutingValidator routing = new MqttRoutingValidator("durian/+/sensors");

    @Test
    void defaultFirmwareTopicsAndUnicodeZoneRemainCompatible() {
        for (String zone : new String[]{"ZONE-MQTT-01", "ZONE-MQTT-02", "ZONE-Đất-01"}) {
            assertThat(routing.rejection("durian/" + zone + "/sensors", zone)).isNull();
        }
    }

    @Test
    void exactTopicAndConfiguredLiteralNamespaceAndSuffixAreHonored() {
        var exact = new MqttRoutingValidator("durian/ZONE-MQTT-01/sensors");
        assertThat(exact.rejection("durian/ZONE-MQTT-01/sensors", "ZONE-MQTT-01")).isNull();
        assertThat(exact.rejection("durian/ZONE-MQTT-02/sensors", "ZONE-MQTT-02"))
                .isEqualTo(MqttRoutingValidator.Rejection.TOPIC_OUTSIDE_FILTER);
        var custom = new MqttRoutingValidator("orchard/+/telemetry");
        assertThat(custom.rejection("orchard/ZONE-MQTT-01/telemetry", "ZONE-MQTT-01")).isNull();
        assertThat(custom.rejection("durian/ZONE-MQTT-01/sensors", "ZONE-MQTT-01"))
                .isEqualTo(MqttRoutingValidator.Rejection.TOPIC_OUTSIDE_FILTER);
    }

    @Test
    void springBindsTheSameMqttTopicFilterPropertyUsedForSubscription() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(
                    new MapPropertySource("TEST-routing", Map.of("mqtt.topic-filter", "orchard/+/telemetry")));
            context.register(MqttRoutingValidator.class);
            context.refresh();
            assertThat(context.getBean(MqttRoutingValidator.class).rejection("orchard/ZONE-MQTT-01/telemetry",
                    "ZONE-MQTT-01")).isNull();
            assertThat(context.getBean(MqttRoutingValidator.class).rejection("durian/ZONE-MQTT-01/sensors",
                    "ZONE-MQTT-01")).isEqualTo(MqttRoutingValidator.Rejection.TOPIC_OUTSIDE_FILTER);
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"durian", "durian/ZONE-MQTT-01", "durian//sensors", "durian/ /sensors",
            "/ZONE-MQTT-01/sensors", "durian/ZONE-MQTT-01/", "durian/ZONE-MQTT-01/sensors/extra", "durian/+/sensors",
            "durian/#/sensors", "durian/ZONE\n01/sensors"})
    void malformedTopicCannotEstablishRouting(String topic) {
        assertThat(routing.rejection(topic, "ZONE-MQTT-01")).isEqualTo(MqttRoutingValidator.Rejection.MALFORMED_TOPIC);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t", "ZONE/02", "ZONE+02", "ZONE#02", "ZONE\n02"})
    void invalidPayloadZoneIsRejected(String zone) {
        assertThat(routing.rejection("durian/ZONE-MQTT-01/sensors", zone))
                .isEqualTo(MqttRoutingValidator.Rejection.INVALID_PAYLOAD_ZONE);
    }

    @Test
    void zoneComparisonIsExactWithoutTrimmingOrCaseAliasing() {
        for (String zone : new String[]{"ZONE-MQTT-02", "zone-mqtt-01", " ZONE-MQTT-01"}) {
            assertThat(routing.rejection("durian/ZONE-MQTT-01/sensors", zone))
                    .isEqualTo(MqttRoutingValidator.Rejection.TOPIC_ZONE_MISMATCH);
        }
    }

    @Test
    void nulUnpairedSurrogateAndOverlongWireTopicAreRejected() {
        for (String topic : new String[]{"durian/ZONE\0/sensors", "durian/ZONE\uD800/sensors",
                "durian/" + "x".repeat(65536) + "/sensors"}) {
            assertThat(routing.rejection(topic, "ZONE-MQTT-01"))
                    .isEqualTo(MqttRoutingValidator.Rejection.MALFORMED_TOPIC);
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"durian/#", "durian/+/+", "+/+/sensors", "durian/+/sensors/#", "durian/ZONE+/sensors",
            "durian//sensors", "durian/ /sensors", "durian/+/sensors\n"})
    void ambiguousOrInvalidSubscriptionIsAnExplicitContractError(String filter) {
        assertThatThrownBy(() -> new MqttRoutingValidator(filter)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("MQTT_ROUTING_CONTRACT_UNSUPPORTED:");
    }
}
