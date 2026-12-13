package ctu.project.duricare.care.planning;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.care.planning.ai.repository.CareAiContextRepository;
import ctu.project.duricare.care.planning.ai.service.CareAiFailure;
import ctu.project.duricare.care.planning.ai.service.CareAiOutputDiagnostic;
import ctu.project.duricare.care.planning.ai.service.CareAiOutputDiagnostic.Field;
import ctu.project.duricare.care.planning.ai.service.CareAiOutputDiagnostic.Reason;
import ctu.project.duricare.care.planning.ai.service.CareAiProposalValidator;
import ctu.project.duricare.care.planning.ai.service.CareAiProtocol;
import ctu.project.duricare.care.planning.service.CareCommandCodec;
import ctu.project.duricare.care.planning.service.CareEnvelopeValidator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CareAiValidatorTest {
    private final CareAiProposalValidator validator = new CareAiProposalValidator(CareAiTestData.CLOCK);

    @ParameterizedTest
    @ValueSource(strings = {"50", "60", "100", "150", "200"})
    void acceptsVariableDosesAndRecomputesEveryNutrient(String grams) {
        var output = CareAiTestData.output("FERTILIZE");
        ((ObjectNode) output.at("/tasks/0/products/0")).put("gramsPerTree", grams);
        var result = validator.validate(output, CareAiTestData.context());
        var task = result.at("/normalizedDraft/tasks/0");
        assertThat(task.get("products").get(0).get("gramsPerTree").asString()).isEqualTo(grams);
        assertThat(task.get("totalProductGrams").asString()).isEqualTo(Integer.toString(Integer.parseInt(grams) * 2));
        assertThat(task.get("reservation").get("N").asString())
                .isEqualTo(Integer.toString(Integer.parseInt(grams) / 5));
        assertThat(task.get("title").asString()).isNotEqualTo("TEST suggestion");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "49", "55", "201", "-1", "1e2", "0100", "100.0", "NaN", "999999999999999999999"})
    void rejectsDoseOutsideCanonicalReviewedEnvelope(String grams) {
        var output = CareAiTestData.output("FERTILIZE");
        ((ObjectNode) output.at("/tasks/0/products/0")).put("gramsPerTree", grams);
        assertThatThrownBy(() -> validator.validate(output, CareAiTestData.context()))
                .isInstanceOf(RuntimeException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"totalNutrients", "fractions", "permission", "url", "toolCall", "approved"})
    void rejectsSelfAuthoredAuthorityAndTotals(String key) {
        var output = CareAiTestData.output("FERTILIZE");
        ((ObjectNode) output.at("/tasks/0")).put(key, "UNTRUSTED");
        assertThatThrownBy(() -> validator.validate(output, CareAiTestData.context()))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void fixtureExceedingCycleCeilingIsNotAdoptable() {
        var context = CareAiTestData.context();
        ((ObjectNode) context.get("ledger")).set("completedTotal", CareAiTestData.nutrients("10", "0", "0"));
        ((ObjectNode) context.get("ledger")).set("reservedTotal", CareAiTestData.nutrients("5", "0", "0"));
        ((ObjectNode) context.get("envelope")).set("ceilingPerTree", CareAiTestData.nutrients("15", "15", "15"));
        assertDiagnostic(CareAiTestData.output("FERTILIZE"), context, 409, "CCP_BUDGET_EXCEEDED",
                Reason.FERTILIZER_CYCLE_BUDGET, Field.LEDGER, -1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-12-06", "2026-12-21", "2027-01-01"})
    void rejectsOutOfWindowDates(String day) {
        var output = CareAiTestData.output("FERTILIZE");
        ((ObjectNode) output.at("/tasks/0")).put("scheduledDate", day);
        assertThatThrownBy(() -> validator.validate(output, CareAiTestData.context()))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void rejectsUnknownAndMissingSourceHandles() {
        for (String handle : Set.of("source-999", "observation-1", "SYSTEM")) {
            var output = CareAiTestData.output("FERTILIZE");
            ((ObjectNode) output.at("/tasks/0")).set("evidenceHandles",
                    CareCommandCodec.JSON.createArrayNode().add(handle));
            assertThatThrownBy(() -> validator.validate(output, CareAiTestData.context()))
                    .isInstanceOf(RuntimeException.class);
        }
    }

    @Test
    void requiredVerifiedFieldFactCannotBeReplacedByRawMgKg() {
        var context = CareAiTestData.context();
        ((ObjectNode) context.get("envelope")).set("requiredInputs",
                CareCommandCodec.JSON.createArrayNode().add(CareCommandCodec.JSON.createObjectNode().put("factId", "N")
                        .put("unit", "mg/kg").put("method", "REVIEWED-LAB").put("maxAgeSeconds", "3600")));
        assertDiagnostic(CareAiTestData.output("FERTILIZE"), context, 422, "CCPA_NEEDS_INPUT",
                Reason.FERTILIZER_INPUT_REQUIRED, Field.INPUT_FACTS, 0);
    }

    @Test
    void normalPathRejectsSimulationOnlyEnvelope() {
        var context = CareAiTestData.context();
        ((ObjectNode) context.get("envelope")).put("simulationOnly", true);
        assertDiagnostic(CareAiTestData.output("FERTILIZE"), context, 422, "CCPA_NO_APPROVED_ENVELOPE",
                Reason.FERTILIZER_ENVELOPE_INVALID, Field.ENVELOPE_ID, 0);
    }

    @Test
    void rejectsRepeatedEventsWithinMinimumSpacing() {
        var output = CareAiTestData.output("FERTILIZE");
        var second = (ObjectNode) output.at("/tasks/0").deepCopy();
        second.put("localId", "two").put("scheduledDate", "2026-12-08");
        ((ArrayNode) output.get("tasks")).add(second);
        assertDiagnostic(output, CareAiTestData.context(), 422, "CCPA_VALIDATION_FAILED",
                Reason.FERTILIZER_MINIMUM_SPACING, Field.SCHEDULED_DATE, 1);
    }

    @Test
    void differentiatesMissingCitationFromWrongEnvelope() {
        var context = CareAiTestData.context();
        ((ArrayNode) context.get("observations")).add(CareCommandCodec.JSON.createObjectNode().put("handle",
                "observation-1"));
        var output = CareAiTestData.output("FERTILIZE");
        var task = (ObjectNode) output.at("/tasks/0");
        task.set("evidenceHandles", CareCommandCodec.JSON.createArrayNode().add("observation-1"));
        assertDiagnostic(output, context, 422, "CCPA_VALIDATION_FAILED", Reason.FERTILIZER_SOURCE_REQUIRED,
                Field.EVIDENCE_HANDLES, 0);

        task.set("evidenceHandles", CareCommandCodec.JSON.createArrayNode().add("source-1"));
        task.put("envelopeId", "different-envelope");
        assertDiagnostic(output, context, 422, "CCPA_VALIDATION_FAILED", Reason.FERTILIZER_ENVELOPE_MISMATCH,
                Field.ENVELOPE_ID, 0);
    }

    @Test
    void differentiatesRuleWindowAndProductLookupFromRequestWindow() {
        var context = CareAiTestData.context();
        var event = (ObjectNode) context.at("/envelope/eventConstraints/0");
        event.put("windowStart", "2026-12-08");
        var output = CareAiTestData.output("FERTILIZE");
        assertDiagnostic(output, context, 422, "CCP_RULE_NOT_APPLICABLE", Reason.FERTILIZER_EVENT_WINDOW,
                Field.SCHEDULED_DATE, 0);
        event.put("windowStart", "2026-12-07");

        var task = (ObjectNode) output.at("/tasks/0");
        task.put("eventConstraintId", "unknown-event");
        assertDiagnostic(output, context, 422, "CCPA_NEEDS_INPUT", Reason.FERTILIZER_EVENT_CONSTRAINT,
                Field.EVENT_CONSTRAINT_ID, 0);
        task.put("eventConstraintId", "test-window");

        ((ObjectNode) task.at("/products/0")).put("productId", "unknown-product");
        assertDiagnostic(output, context, 422, "CCPA_NEEDS_INPUT", Reason.FERTILIZER_PRODUCT_LOOKUP,
                Field.PRODUCT_ID, 0);
    }

    @Test
    void distinguishesDoseMixtureAndEventNutrientRejectionsWithSamePublicCode() {
        var context = CareAiTestData.context();
        var output = CareAiTestData.output("FERTILIZE");
        var choice = (ObjectNode) output.at("/tasks/0/products/0");
        choice.put("gramsPerTree", "55");
        assertDiagnostic(output, context, 422, "CCP_INVALID_RECIPE", Reason.FERTILIZER_PRODUCT_DOSE,
                Field.GRAMS_PER_TREE, 0);
        choice.put("gramsPerTree", "100");

        var otherProduct = ((ObjectNode) context.at("/envelope/allowedProducts/0")).deepCopy()
                .put("productId", "OTHER-LABEL");
        ((ArrayNode) context.at("/envelope/allowedProducts")).add(otherProduct);
        var choices = (ArrayNode) output.at("/tasks/0/products");
        choices.add(choice.deepCopy().put("productId", "OTHER-LABEL"));
        assertDiagnostic(output, context, 422, "CCP_INVALID_RECIPE", Reason.FERTILIZER_PRODUCT_MIXTURE,
                Field.PRODUCTS, 0);
        choices.remove(1);

        ((ObjectNode) context.at("/envelope/eventConstraints/0")).set("maximumPerTree",
                CareAiTestData.nutrients("5", "20", "20"));
        assertDiagnostic(output, context, 422, "CCP_INVALID_RECIPE", Reason.FERTILIZER_EVENT_NUTRIENTS,
                Field.PRODUCTS, 0);
    }

    @Test
    void maximumEventRejectionIdentifiesSecondTaskAfterSpacingPasses() {
        var context = CareAiTestData.context();
        ((ObjectNode) context.at("/envelope/eventConstraints/0")).put("maxEvents", "1");
        var output = CareAiTestData.output("FERTILIZE");
        var second = ((ObjectNode) output.at("/tasks/0")).deepCopy()
                .put("localId", "two").put("scheduledDate", "2026-12-10");
        ((ArrayNode) output.get("tasks")).add(second);
        assertDiagnostic(output, context, 422, "CCPA_VALIDATION_FAILED", Reason.FERTILIZER_MAXIMUM_EVENTS,
                Field.EVENT_CONSTRAINT_ID, 1);
    }

    @Test
    void incompleteLedgerReportsProposalLevelRejection() {
        var context = CareAiTestData.context();
        ((ObjectNode) context.get("ledger")).put("status", "INCOMPLETE");
        assertDiagnostic(CareAiTestData.output("FERTILIZE"), context, 422, "CCPA_NEEDS_INPUT",
                Reason.FERTILIZER_LEDGER_INCOMPLETE, Field.LEDGER, -1);
    }

    private void assertDiagnostic(ObjectNode output, ObjectNode context, int status, String code,
            Reason reason, Field field, int taskIndex) {
        CareAiFailure failure = assertThrows(CareAiFailure.class, () -> validator.validate(output, context));
        assertThat(failure.status()).isEqualTo(status);
        assertThat(failure).hasMessage(code);
        assertThat(failure.diagnostic()).isEqualTo(new CareAiOutputDiagnostic(reason, field, taskIndex));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"a\":1}", "{\"a\":\"one\",\"a\":\"two\"}", "{} {}", "```json {} ```"})
    void strictOutputParsingRejectsNumbersDuplicatesTrailingOrMarkdown(String input) {
        assertThatThrownBy(() -> CareAiProtocol.decode(input.getBytes(StandardCharsets.UTF_8), 65536))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void requestUnionAndSignedBigintBoundary() {
        var request = CareAiTestData.request("a".repeat(64), "1");
        request.put("farmId", "9223372036854775807");
        assertThat(CareAiProtocol.request(request, CareAiTestData.CLOCK).farmId()).isEqualTo("9223372036854775807");
        request.put("farmId", "9223372036854775808");
        assertThatThrownBy(() -> CareAiProtocol.request(request, CareAiTestData.CLOCK))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void normalizedTaskMutationIsDetectedAtActivation() {
        var context = CareAiTestData.context();
        var task = (ObjectNode) validator.validate(CareAiTestData.output("FERTILIZE"), context)
                .at("/normalizedDraft/tasks/0");
        task.put("totalProductGrams", "999");
        assertThatThrownBy(() -> new CareEnvelopeValidator().revalidate(context.get("envelope"), task,
                LocalDate.parse("2026-12-07"), CareAiTestData.CLOCK.instant())).hasMessage("CCP_STALE_CONTEXT");
    }
    @Test
    void sharedCanonicalVectorsMatchScalarOrderingAndUtf8Hash() throws Exception {
        var vectors = CareCommandCodec.JSON
                .readTree(Files.readString(Path.of("src/test/resources/care-ai/canonical-vectors.json")));
        for (var vector : vectors) {
            assertThat(CareCommandCodec.canonical(vector.get("input"))).isEqualTo(vector.get("canonical").asString());
            assertThat(CareAiProtocol.hash("CCP-AI-REQUEST-1", vector.get("input")))
                    .isEqualTo(vector.get("requestSha256").asString());
        }
    }

    @Test
    void historicalDoseUsesEffectiveActualsAndNeverCopiesPrivateNotesOrPlannedDose() {
        var payload = CareAiTestData.output("FERTILIZE").at("/tasks/0").deepCopy();
        ((ObjectNode) payload).put("note", "PRIVATE_NOTES");
        var actualProduct = CareCommandCodec.JSON.createObjectNode().put("productCode", "TEST-ACTUAL")
                .put("gramsPerTree", "150").put("labelEvidence", "PRIVATE_LABEL");
        actualProduct.set("fractions", CareAiTestData.nutrients("0.1", "0.05", "0.1"));
        var actuals = CareCommandCodec.JSON.createObjectNode().put("actualTreeCount", "2").put("note", "PRIVATE_NOTES");
        actuals.set("actualProducts", CareCommandCodec.JSON.createArrayNode().add(actualProduct));
        var execution = Map.<String, Object>of("id", UUID.randomUUID(), "performed_at",
                Timestamp.from(CareAiTestData.CLOCK.instant()), "actuals", actuals, "contribution",
                CareAiTestData.nutrients("30", "15", "30"), "factual_validation", "REPORTED_NOT_VALIDATED");
        var projected = CareAiContextRepository.effectiveEvent(payload, execution);
        assertThat(projected.at("/actualProducts/0/gramsPerTree").asString()).isEqualTo("150");
        assertThat(projected.get("actualTreeCount").asString()).isEqualTo("2");
        assertThat(projected.get("actualContribution").get("N").asString()).isEqualTo("30");
        assertThat(projected.has("products")).isFalse();
        assertThat(projected.toString()).doesNotContain("PRIVATE_NOTES", "PRIVATE_LABEL");
    }

}
