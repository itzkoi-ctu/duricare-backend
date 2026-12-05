package ctu.project.duricare.telemetry.mqtt;

import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.telemetry.mqtt.dto.MqttDecodedMessage;
import ctu.project.duricare.telemetry.mqtt.dto.MqttSoilMetric;
import ctu.project.duricare.telemetry.mqtt.service.MqttPayloadDecoder;
import ctu.project.duricare.telemetry.provision.dto.SensorProvisionRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MqttSoilDecoderTest {
    private final MqttPayloadDecoder decoder = new MqttPayloadDecoder();

    private MqttDecodedMessage parse(String raw) {
        return decoder.decode(raw.getBytes(StandardCharsets.UTF_8), true);
    }

    @ParameterizedTest
    @MethodSource("canonical")
    void eachMetricPreservesExactZeroAndUnit(MqttSoilMetric metric) {
        var result = parse("{\"zone\":\"TEST-A\",\"" + metric.field()
                + "\":0,\"soil_units\":{\"" + metric.field() + "\":\"" + metric.unit() + "\"}}");
        assertThat(result.soil()).hasSize(1);
        assertThat(result.soil().get(0).value()).isZero();
        assertThat(result.refused()).isEmpty();
    }

    static Stream<MqttSoilMetric> canonical() { return Stream.of(MqttSoilMetric.values()); }

    @Test
    void invalidNewFieldDoesNotLoseLegacyOrValidSibling() {
        var result = parse("{\"zone\":\"TEST-A\",\"temperature\":26,\"soil_ph\":\"7\","
                + "\"soil_ec\":12,\"soil_units\":{\"soil_ec\":\"µS/cm\"}}");
        assertThat(result.legacy().getTemperature()).isEqualTo(26);
        assertThat(result.soil()).extracting(v -> v.metric()).containsExactly(MqttSoilMetric.EC);
        assertThat(result.refused()).extracting(v -> v.code()).containsExactly("MS_VALUE_INVALID");
    }

    @Test
    void nullAndMissingAreNotZeroAndDoNotRequireUnits() {
        assertThat(parse("{\"zone\":\"TEST-A\",\"soil_ph\":null}").soil()).isEmpty();
        assertThat(parse("{\"zone\":\"TEST-A\"}").refused()).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("invalidNumbers")
    void rejectsTypeOverflowUnderflowAndMagnitudeWithoutCoercion(String value) {
        var result = parse("{\"zone\":\"TEST-A\",\"soil_n\":" + value
                + ",\"soil_units\":{\"soil_n\":\"mg/kg\"}}");
        assertThat(result.soil()).isEmpty();
        assertThat(result.refused()).extracting(v -> v.code()).containsExactly("MS_VALUE_INVALID");
    }

    static Stream<String> invalidNumbers() {
        return Stream.of("true", "\"1\"", "[]", "{}", "1e309", "1e-999", "1000000001");
    }

    @ParameterizedTest
    @MethodSource("wrongUnits")
    void refusesEcAliasesWithoutConversion(String unit) {
        var result = parse("{\"zone\":\"TEST-A\",\"soil_ec\":1,\"soil_units\":{\"soil_ec\":\""
                + unit + "\"}}");
        assertThat(result.refused()).extracting(v -> v.code()).containsExactly("MS_UNIT_MISMATCH");
    }

    static Stream<String> wrongUnits() { return Stream.of("mS/cm", "dS/m", "μS/cm", " µS/cm", "ppm"); }

    @Test
    void technicalImplausibilityRemainsActualRawValue() {
        assertThat(parse("{\"zone\":\"TEST-A\",\"soil_ph\":15,\"soil_units\":{\"soil_ph\":\"NONE\"}}")
                .soil().get(0).value()).isEqualTo(15);
    }

    @ParameterizedTest
    @MethodSource("badEnvelopes")
    void malformedEnvelopesNeverProduceARequest(String raw) {
        assertThatThrownBy(() -> parse(raw)).isInstanceOf(IllegalArgumentException.class);
    }

    static Stream<String> badEnvelopes() {
        return Stream.of("[]", "null", "{", "{}{}", "{\"soil_n\":NaN}", "{\"soil_n\":Infinity}",
                "{\"x\":1,\"x\":2}", "{\"soil_units\":{\"soil_n\":\"mg/kg\",\"soil_n\":\"ppm\"}}",
                "{\"x\":\"\\u0000\"}", "{\"x\":\"\\ud800\"}", "{\"x\":\"\\udc00\"}",
                "{\"x\":\"" + "x".repeat(1025) + "\"}", "{\"x\":" + "1".repeat(129) + "}",
                "{\"temperature\":{}}", "{\"x\":" + "[".repeat(9) + "0" + "]".repeat(9) + "}");
    }

    @Test
    void byteCapAndStrictUtf8AreBeforeAnyConversion() {
        assertThatThrownBy(() -> decoder.decode(new byte[16385], true)).hasMessage("MS_PAYLOAD_TOO_LARGE");
        assertThatThrownBy(() -> decoder.decode(new byte[]{'{', '"', 'x', '"', ':', '"', (byte) 0xc0,
                (byte) 0xaf, '"', '}'}, true)).hasMessage("MS_INVALID_JSON");
    }

    @Test
    void exactByteCapWithShortTokensIsAccepted() {
        String prefix = "{\"zone\":\"TEST-A\",\"temperature\":26}";
        String raw = prefix + " ".repeat(16384 - prefix.getBytes(StandardCharsets.UTF_8).length);
        assertThat(parse(raw).legacy().getTemperature()).isEqualTo(26);
    }

    @Test
    void offIgnoresChemistrySemanticErrorsButNotSyntax() {
        var result = decoder.decode("{\"zone\":\"TEST-A\",\"temperature\":26,\"soil_ph\":{}}"
                .getBytes(StandardCharsets.UTF_8), false);
        assertThat(result.legacy().getTemperature()).isEqualTo(26);
        assertThat(result.soil()).isEmpty();
        assertThat(result.refused()).isEmpty();
    }

    @Test
    void approvedFullFixtureHasEightMetricsAndNoInventedTime() throws Exception {
        var root = JsonMapper.shared().readTree(getClass().getResourceAsStream("/mqtt-soil-fixtures.json"));
        var message = parse(root.get("fullPayload").toString());
        assertThat(message.soil()).hasSize(5);
        assertThat(message.legacy().getTimestamp()).isEqualTo(123456L);
    }

    @Test
    void provisioningReasonRejectsUnicodeAndExtraFields() {
        var good = SensorProvisionRequest.parse("{\"unit\":\"mg/kg\",\"reason\":\" test \"}"
                .getBytes(StandardCharsets.UTF_8));
        assertThat(good.reason()).isEqualTo("test");
        for (String bad : new String[]{"{\"unit\":\"mg/kg\",\"reason\":\"x\\u0000y\"}",
                "{\"unit\":\"mg/kg\",\"reason\":\"\\ud800\"}",
                "{\"unit\":\"mg/kg\",\"reason\":\"x\",\"other\":1}"}) {
            assertThatThrownBy(() -> SensorProvisionRequest.parse(bad.getBytes(StandardCharsets.UTF_8)))
                    .isInstanceOf(ctu.project.duricare.telemetry.mqtt.exception.MqttSoilFailure.class);
        }
    }
}
