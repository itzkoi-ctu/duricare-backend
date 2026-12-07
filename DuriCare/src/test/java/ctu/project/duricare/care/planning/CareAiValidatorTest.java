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
import ctu.project.duricare.care.planning.ai.service.CareAiProposalValidator;
import ctu.project.duricare.care.planning.ai.service.CareAiProtocol;
import ctu.project.duricare.care.planning.service.CareCommandCodec;
import ctu.project.duricare.care.planning.service.CareEnvelopeValidator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
        assertThatThrownBy(() -> validator.validate(CareAiTestData.output("FERTILIZE"), context))
                .hasMessage("CCP_BUDGET_EXCEEDED");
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
        assertThatThrownBy(() -> validator.validate(CareAiTestData.output("FERTILIZE"), context))
                .hasMessage("CCPA_NEEDS_INPUT");
    }

    @Test
    void normalPathRejectsSimulationOnlyEnvelope() {
        var context = CareAiTestData.context();
        ((ObjectNode) context.get("envelope")).put("simulationOnly", true);
        assertThatThrownBy(() -> validator.validate(CareAiTestData.output("FERTILIZE"), context))
                .hasMessage("CCPA_NO_APPROVED_ENVELOPE");
    }

    @Test
    void rejectsRepeatedEventsWithinMinimumSpacing() {
        var output = CareAiTestData.output("FERTILIZE");
        var second = (ObjectNode) output.at("/tasks/0").deepCopy();
        second.put("localId", "two").put("scheduledDate", "2026-12-08");
        ((ArrayNode) output.get("tasks")).add(second);
        assertThatThrownBy(() -> validator.validate(output, CareAiTestData.context()))
                .hasMessage("CCPA_VALIDATION_FAILED");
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
