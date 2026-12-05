package ctu.project.duricare.farm.setup.controller;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.farm.dto.FarmRequest;
import ctu.project.duricare.farm.setup.exception.FarmSetupFailure;
import ctu.project.duricare.farm.setup.service.FarmSetupRules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FarmSetupRulesTest {
    static final JsonMapper JSON = JsonMapper.builder().build();
    static Stream<Arguments> reviewedExamples() throws Exception {
        var rows = JSON.readTree(Files.readAllBytes(Path.of("src/test/resources/farm-setup-examples.json")))
                .path("textBoundaryFixtures");
        var list = new ArrayList<Arguments>();
        for (var row : rows) {
            list.add(Arguments.of(row.path("case").asString(), row));
        }
        return list.stream();
    }
    @ParameterizedTest(name = "{0}")
    @MethodSource("reviewedExamples")
    void approvedC0V2UnicodeExamples(String name, JsonNode row) {
        byte[] bytes = row.has("wireBodyHex")
                ? HexFormat.of().parseHex(row.path("wireBodyHex").asString())
                : row.path("wireBody").asString().getBytes(StandardCharsets.UTF_8);
        if (row.path("expectedHttp").asInt() == 400) {
            assertThatThrownBy(() -> FarmSetupInputAdvice.validate(bytes, true, false))
                    .isInstanceOfSatisfying(FarmSetupFailure.class, e -> {
                        assertThat(e.status()).isEqualTo(400);
                        assertThat(e.code()).isEqualTo("FS_VALIDATION");
                        assertThat(e.fields().get(0).field())
                                .isEqualTo(row.path("expectedFieldErrors").get(0).path("field").asString());
                        assertThat(e.fields().get(0).code())
                                .isEqualTo(row.path("expectedFieldErrors").get(0).path("code").asString());
                    });
        } else {
            assertThatCode(() -> FarmSetupInputAdvice.validate(bytes, true, true)).doesNotThrowAnyException();
        }
    }
    @Test
    void partialProfileNormalizesWithoutFabricatingValues() {
        assertThat(FarmSetupRules.normalize(new FarmRequest("  TEST Farm \u2003", " \t ", null, null, null)))
                .isEqualTo(new FarmRequest("TEST Farm", null, null, null, null));
    }
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t\n"})
    void nameRequired(String name) {
        invalid(() -> FarmSetupRules.normalize(new FarmRequest(name, null, null, null, null)));
    }
    @Test
    void textLengthsUseUtf16NotCodePoints() {
        assertThatCode(() -> FarmSetupRules.normalize(new FarmRequest("🌳".repeat(127) + "A", null, null, null, null)))
                .doesNotThrowAnyException();
        invalid(() -> FarmSetupRules.normalize(new FarmRequest("🌳".repeat(128), null, null, null, null)));
        invalid(() -> FarmSetupRules.normalize(new FarmRequest("Farm", "X".repeat(256), null, null, null)));
    }
    @ParameterizedTest
    @ValueSource(doubles = {0, -1, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void noInvalidArea(double area) {
        invalid(() -> FarmSetupRules.normalize(new FarmRequest("Farm", null, area, null, null)));
    }
    @Test
    void coordinatesArePairedFiniteAndBoundedAndExplicitZeroIsValid() {
        for (var r : List.of(new FarmRequest("Farm", null, null, 1.0, null),
                new FarmRequest("Farm", null, null, null, 2.0), new FarmRequest("Farm", null, null, 91.0, 0.0),
                new FarmRequest("Farm", null, null, 0.0, -181.0),
                new FarmRequest("Farm", null, null, Double.NaN, 0.0))) {
            invalid(() -> FarmSetupRules.normalize(r));
        }
        assertThat(FarmSetupRules.normalize(new FarmRequest("Farm", null, null, -0.0, 0.0)).latitude()).isEqualTo(0.0);
        assertThatCode(() -> FarmSetupRules.normalize(new FarmRequest("Farm", null, Double.MAX_VALUE, 90.0, -180.0)))
                .doesNotThrowAnyException();
    }
    @ParameterizedTest
    @ValueSource(strings = {"{\"name\":12}", "{\"name\":\"Farm\",\"area\":\"1\"}",
            "{\"name\":\"Farm\",\"latitude\":true}", "[]", "null", "{\"name\":\"Farm\"} {}"})
    void wireTypesAreNotCoerced(String json) {
        invalid(() -> FarmSetupInputAdvice.validate(json.getBytes(StandardCharsets.UTF_8), true, false));
    }
    @Test
    void unknownPropertiesRejectedOnlyOnKeyedBridge() {
        byte[] raw = "{\"name\":\"Farm\",\"extra\":1}".getBytes(StandardCharsets.UTF_8);
        invalid(() -> FarmSetupInputAdvice.validate(raw, true, true));
        assertThatCode(() -> FarmSetupInputAdvice.validate(raw, true, false)).doesNotThrowAnyException();
    }
    @Test
    void operationKeysAreUnambiguousCanonicalV4() {
        String key = "11111111-1111-4111-8111-111111111111";
        assertThat(FarmSetupRules.operation(key)).isEqualTo(UUID.fromString(key));
        assertThat(FarmSetupRules.operation((List<String>) null)).isNull();
        for (var values : List.of(List.of(key, key), List.of(key + "," + key),
                List.of("00000000-0000-0000-0000-000000000000"), List.of(key.toUpperCase(Locale.ROOT) + " "),
                List.of("11111111-1111-1111-8111-111111111111"))) {
            assertThatThrownBy(() -> FarmSetupRules.operation(values)).isInstanceOfSatisfying(FarmSetupFailure.class,
                    e -> assertThat(e.code()).isEqualTo("FS_INVALID_OPERATION_ID"));
        }
    }
    @Test
    void canonicalBytesPinFieldOrderNullsNumbersAndControls() {
        String expected = "{\"contractVersion\":\"FARM-SETUP-001-v1\",\"actorId\":11,\"kind\":\"FARM_CREATE\",\"payload\":{\"name\":\"Farm\\t🌳\",\"location\":null,\"area\":1.0,\"latitude\":0.0,\"longitude\":0.0}}";
        var r = new FarmRequest("Farm\t🌳", null, 1.0, -0.0, 0.0);
        assertThat(FarmSetupRules.farmCanonical(11, r)).isEqualTo(expected);
        assertThat(FarmSetupRules.hash(expected))
                .isEqualTo("0494414e28f61975f981939bf01e37ebcc41690c175e6338ed3fb1e320eff84e");
        assertThat(FarmSetupRules.farmCanonical(11, new FarmRequest(" Farm\t🌳 ", "", 1.0, 0.0, 0.0)))
                .isEqualTo(expected);
        assertThat(FarmSetupRules.ownerCanonical(11, "owner@example.invalid", 101)).isEqualTo(
                "{\"contractVersion\":\"FARM-SETUP-001-v1\",\"actorId\":11,\"kind\":\"OWNER_CREATE\",\"payload\":{\"email\":\"owner@example.invalid\",\"farmId\":101}}");
    }
    @Test
    void invalidTextCannotAcquireARepairedCanonicalIdentity() {
        invalid(() -> FarmSetupRules.farmCanonical(11, new FarmRequest("Farm\0A", null, null, null, null)));
        invalid(() -> FarmSetupRules.farmCanonical(11, new FarmRequest("Farm", "\ud800", null, null, null)));
        assertThat(FarmSetupRules.farmCanonical(11, new FarmRequest("Farm\\u0000A", null, null, null, null)))
                .contains("\\\\u0000");
    }
    @Test
    void lockAndHashBindActorAndNotOperationKind() {
        UUID id = UUID.fromString("11111111-1111-4111-8111-111111111111");
        assertThat(FarmSetupRules.lock(11, id))
                .isEqualTo(ByteBuffer.wrap(FarmSetupRules.digest("FARM-SETUP-001-v1:11:" + id)).getLong());
        assertThat(FarmSetupRules.lock(12, id)).isNotEqualTo(FarmSetupRules.lock(11, id));
    }
    private static void invalid(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(FarmSetupFailure.class);
    }
}
