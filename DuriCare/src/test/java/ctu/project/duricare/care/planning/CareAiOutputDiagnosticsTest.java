package ctu.project.duricare.care.planning;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.care.planning.ai.service.CareAiFailure;
import ctu.project.duricare.care.planning.ai.service.CareAiOutputDiagnostic;
import ctu.project.duricare.care.planning.ai.service.CareAiOutputDiagnostic.Field;
import ctu.project.duricare.care.planning.ai.service.CareAiOutputDiagnostic.Reason;
import ctu.project.duricare.care.planning.ai.service.CareAiProposalValidator;
import ctu.project.duricare.care.planning.ai.service.CareAiProtocol;
import ctu.project.duricare.care.planning.service.CareCommandCodec;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CareAiOutputDiagnosticsTest {
    private final CareAiProposalValidator validator = new CareAiProposalValidator(CareAiTestData.CLOCK);

    static Stream<Arguments> invalidJson() {
        return Stream.of(Arguments.of("", Reason.EMPTY_BODY), Arguments.of("  \n\t", Reason.EMPTY_BODY),
                Arguments.of("{", Reason.JSON_SYNTAX), Arguments.of("{} {}", Reason.JSON_SYNTAX),
                Arguments.of("```json {} ```", Reason.JSON_SYNTAX),
                Arguments.of("{\"private-key\":\"first\",\"private-key\":\"second\"}", Reason.JSON_SYNTAX),
                Arguments.of("{\"summary\":12}", Reason.SCALAR_TYPE),
                Arguments.of("{\"summary\":\"line\\nbreak\"}", Reason.TEXT_CHARACTERS),
                Arguments.of("{\"summary\":\"\\u0000\"}", Reason.TEXT_CHARACTERS),
                Arguments.of("{\"summary\":\"\\ud800\"}", Reason.TEXT_CHARACTERS),
                Arguments.of("{\"summary\":\"\\udc00\"}", Reason.TEXT_CHARACTERS),
                Arguments.of("{\"summary\":\"" + "a".repeat(2001) + "\"}", Reason.TEXT_LIMIT));
    }

    @ParameterizedTest
    @MethodSource("invalidJson")
    void strictDecodeHasSafeReasonAndOriginalPublicCode(String input, Reason reason) {
        var error = assertThrows(CareAiFailure.class,
                () -> CareAiProtocol.decode(input.getBytes(StandardCharsets.UTF_8), 65536));
        assertThat(error.getMessage()).isEqualTo("CCPA_INVALID_OUTPUT");
        assertThat(error.status()).isEqualTo(400);
        assertThat(error.diagnostic().reason()).isEqualTo(reason);
        assertThat(error.getCause()).isNull();
    }

    @Test
    void byteUtf8DepthAndArrayBoundsStayFailClosed() {
        assertReason(() -> CareAiProtocol.decode(null, 65536), Reason.EMPTY_BODY);
        assertReason(() -> CareAiProtocol.decode(new byte[]{(byte) 0xc3, 0x28}, 65536), Reason.INVALID_UTF8);
        assertReason(() -> CareAiProtocol.decode(new byte[65537], 65536), Reason.BODY_SIZE);
        var nested = CareCommandCodec.JSON.createArrayNode();
        var cursor = nested;
        for (int i = 0; i < 25; i++) {
            var next = CareCommandCodec.JSON.createArrayNode();
            cursor.add(next);
            cursor = next;
        }
        assertReason(() -> decode(nested), Reason.DEPTH_LIMIT);
        var many = CareCommandCodec.JSON.createArrayNode();
        for (int i = 0; i < 101; i++) {
            many.add("bounded");
        }
        assertReason(() -> decode(many), Reason.ARRAY_LIMIT);
    }

    @Test
    void unicodeBoundaryAndSeparateArrayItemsAreValidWithoutNormalizingModelText() {
        var valid = CareAiTestData.output("INSPECT");
        valid.put("summary", "🌱".repeat(1000));
        assertThat(decode(valid).get("summary").asString()).isEqualTo("🌱".repeat(1000));
        assertThat(validator.validate(decode(valid), checkContext()).get("disposition").asString())
                .isEqualTo("VALIDATED_DRAFT");
        valid.put("summary", "🌱".repeat(1001));
        var tooLong = assertThrows(CareAiFailure.class, () -> validator.validate(decode(valid), checkContext()));
        assertThat(tooLong.getMessage()).isEqualTo("CCP_INVALID_REQUEST");
        assertThat(tooLong.diagnostic().field()).isEqualTo(Field.SUMMARY);
        valid.put("summary", "Co\u0302ng viec");
        assertThrows(CareAiFailure.class, () -> validator.validate(decode(valid), checkContext()));
    }

    static Stream<Arguments> invalidTasks() {
        return Stream.of(
                mutation(t -> t.put("localId", "1"), Reason.TASK_ID, Field.LOCAL_ID, "CCPA_INVALID_OUTPUT"),
                mutation(t -> t.put("kind", "FERTILIZE"), Reason.REQUESTED_KIND, Field.KIND, "CCPA_INVALID_OUTPUT"),
                mutation(t -> t.put("envelopeId", "invented"), Reason.NONNUMERIC_FIELDS, Field.TASK,
                        "CCPA_INVALID_OUTPUT"),
                mutation(t -> t.put("eventConstraintId", "invented"), Reason.NONNUMERIC_FIELDS, Field.TASK,
                        "CCPA_INVALID_OUTPUT"),
                mutation(t -> ((ArrayNode) t.get("products")).addObject().put("productId", "private-product"),
                        Reason.NONNUMERIC_FIELDS, Field.TASK, "CCPA_INVALID_OUTPUT"),
                mutation(t -> t.set("evidenceHandles", CareCommandCodec.JSON.createArrayNode()), Reason.EVIDENCE_EMPTY,
                        Field.EVIDENCE_HANDLES, "CCPA_INVALID_OUTPUT"),
                mutation(t -> t.set("evidenceHandles", CareCommandCodec.JSON.createArrayNode().add("private-handle")),
                        Reason.EVIDENCE_UNKNOWN, Field.EVIDENCE_HANDLES, "CCPA_INVALID_OUTPUT"),
                mutation(t -> t.remove("reason"), Reason.OBJECT_FIELDS, Field.TASK, "CCP_INVALID_REQUEST"),
                mutation(t -> t.put("private-unknown-field", "private text"), Reason.OBJECT_FIELDS, Field.TASK,
                        "CCP_INVALID_REQUEST"),
                mutation(t -> t.put("title", " untrimmed"), Reason.FIELD_VALUE, Field.TITLE, "CCP_INVALID_REQUEST"),
                mutation(t -> t.put("scheduledDate", "2026-12-99"), Reason.FIELD_VALUE, Field.SCHEDULED_DATE,
                        "CCP_INVALID_REQUEST"),
                mutation(t -> t.put("scheduledDate", "2026-12-21"), Reason.DATE_WINDOW, Field.SCHEDULED_DATE,
                        "CCPA_VALIDATION_FAILED"));
    }

    private static Arguments mutation(Consumer<ObjectNode> mutation, Reason reason, Field field, String code) {
        return Arguments.of(mutation, reason, field, code);
    }

    @ParameterizedTest
    @MethodSource("invalidTasks")
    void taskFailuresAreClassifiedWithoutChangingExistingCodes(Consumer<ObjectNode> mutation, Reason reason,
            Field field, String code) {
        var output = CareAiTestData.output("INSPECT");
        mutation.accept((ObjectNode) output.at("/tasks/0"));
        var error = assertThrows(CareAiFailure.class, () -> validator.validate(output, checkContext()));
        assertThat(error.getMessage()).isEqualTo(code);
        assertThat(error.diagnostic()).isEqualTo(new CareAiOutputDiagnostic(reason, field, 0));
    }

    @Test
    void duplicateIdentityReportsSecondTaskAndDoesNotAllowExtraTaskKinds() {
        var output = CareAiTestData.output("INSPECT");
        ((ArrayNode) output.get("tasks")).add(output.at("/tasks/0").deepCopy());
        var error = assertThrows(CareAiFailure.class, () -> validator.validate(output, checkContext()));
        assertThat(error.diagnostic()).isEqualTo(new CareAiOutputDiagnostic(Reason.TASK_ID, Field.LOCAL_ID, 1));
    }

    @Test
    void schemaDispositionAndRequiredArrayShapesAreClassified() {
        var output = CareAiTestData.output("INSPECT");
        output.put("schemaVersion", "CCP-AI-OUTPUT-99");
        assertReason(() -> validator.validate(output, checkContext()), Reason.SCHEMA_VERSION);
        output.put("schemaVersion", "CCP-AI-OUTPUT-1").put("disposition", "NEEDS_INPUT");
        assertReason(() -> validator.validate(output, checkContext()), Reason.DISPOSITION);
        output.put("disposition", "PROPOSED").put("tasks", "private text");
        assertReason(() -> validator.validate(output, checkContext()), Reason.ARRAY_SHAPE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"INSPECT", "IRRIGATION_CHECK"})
    void validCheckOnlyPayloadCreatesNonnumericDraftWithoutDoseOrCommand(String kind) {
        var result = validator.validate(decode(CareAiTestData.output(kind)), checkContext());
        assertThat(result.at("/normalizedDraft/numeric").asBoolean()).isFalse();
        assertThat(result.at("/normalizedDraft/tasks/0/kind").asString()).isEqualTo(kind);
        assertThat(result.at("/normalizedDraft/tasks/0/reservation/N").asString()).isEqualTo("0");
        assertThat(result.at("/normalizedDraft/tasks/0/title").asString()).doesNotContain("TEST suggestion");
    }

    @Test
    void completePromptExamplesPassTheActualDecoderAndValidatorInTheirExplicitFictionalContext() {
        var exampleClock = Clock.fixed(Instant.parse("2030-01-01T00:00:00Z"), ZoneOffset.UTC);
        var context = checkContext();
        ((ObjectNode) context.get("request")).put("windowStart", "2030-01-01").put("windowEnd", "2030-01-02");
        ((ArrayNode) context.get("observations")).addObject().put("handle", "EXAMPLE_HANDLE_ONLY");
        var exampleValidator = new CareAiProposalValidator(exampleClock);
        var check = CareAiProtocol.decode(CareAiProtocol.CHECK_ONLY_EXAMPLE.getBytes(StandardCharsets.UTF_8), 65536);
        assertThat(exampleValidator.validate(check, context).get("disposition").asString())
                .isEqualTo("VALIDATED_DRAFT");
        var missing = CareAiProtocol.decode(CareAiProtocol.NEEDS_INPUT_EXAMPLE.getBytes(StandardCharsets.UTF_8), 65536);
        var result = exampleValidator.validate(missing, context);
        assertThat(result.get("disposition").asString()).isEqualTo("NEEDS_INPUT");
        assertThat(result.has("normalizedDraft")).isFalse();
        ((ArrayNode) context.get("observations")).removeAll();
        assertReason(() -> exampleValidator.validate(check, context), Reason.EVIDENCE_UNKNOWN);
    }

    @Test
    void diagnosticLogsOnlyPredefinedMetadataAndExactUtf8DigestNeverPrivateContent() {
        String privateData = "private output / password / email / KB passage / unknown key 🌱";
        var logger = (Logger) LoggerFactory.getLogger(CareAiOutputDiagnostic.class);
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);
        try {
            var id = UUID.randomUUID();
            new CareAiOutputDiagnostic(Reason.EVIDENCE_UNKNOWN, Field.EVIDENCE_HANDLES, 19)
                    .record(3, id, 4, 7, privateData);
            var entry = appender.list.get(0);
            assertThat(entry.getFormattedMessage()).contains(id.toString(), "version=4", "epoch=7",
                    "attemptKind=COMPLETION", "taskIndex=19",
                    "EVIDENCE_UNKNOWN", "EVIDENCE_HANDLES", CareCommandCodec.hash(privateData),
                    "contentBytes=" + privateData.getBytes(StandardCharsets.UTF_8).length)
                    .doesNotContain(privateData, "password", "email", "KB passage", "unknown key");
            assertThat(entry.getThrowableProxy()).isNull();
            for (Object argument : entry.getArgumentArray()) {
                assertThat(String.valueOf(argument)).doesNotContain(privateData);
            }
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
        assertThatThrownBy(() -> new CareAiOutputDiagnostic(Reason.TASK_ID, Field.LOCAL_ID, 20))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CareAiOutputDiagnostic(Reason.TASK_ID, Field.LOCAL_ID, -2))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static void assertReason(Runnable work, Reason reason) {
        assertThat(assertThrows(CareAiFailure.class, work::run).diagnostic().reason()).isEqualTo(reason);
    }

    private static JsonNode decode(JsonNode value) {
        return CareAiProtocol.decode(value.toString().getBytes(StandardCharsets.UTF_8), 65536);
    }

    private static ObjectNode checkContext() {
        var context = CareAiTestData.context();
        context.putNull("envelopeId").putNull("envelope");
        ((ObjectNode) context.get("request")).set("requestedKinds",
                CareCommandCodec.JSON.createArrayNode().add("INSPECT").add("IRRIGATION_CHECK"));
        return context;
    }
}
