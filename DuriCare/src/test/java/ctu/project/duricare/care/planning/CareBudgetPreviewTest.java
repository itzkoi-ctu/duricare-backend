package ctu.project.duricare.care.planning;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessResourceFailureException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.care.planning.dto.CareBudgetCandidate;
import ctu.project.duricare.care.planning.dto.CareBudgetPreview;
import ctu.project.duricare.care.planning.dto.Nutrients;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;
import ctu.project.duricare.care.planning.service.CareBudgetCalculator;
import ctu.project.duricare.care.planning.service.CareBudgetPreviewService;
import ctu.project.duricare.care.planning.service.CareCommandCodec;
import ctu.project.duricare.care.planning.service.CarePlanDocuments;
import ctu.project.duricare.care.planning.service.CareRuleService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

class CareBudgetPreviewTest {
    private final UUID cycleId = UUID.randomUUID();
    private final UUID profileId = UUID.randomUUID();
    private final UUID ruleId = UUID.randomUUID();
    private CarePlanRepository store;
    private CareRuleService rules;
    private CareBudgetPreviewService service;
    private Map<String, Object> cycle;
    private ObjectNode document;
    private ObjectNode draft;
    private ObjectNode artifact;
    private CareBudgetCandidate input;
    private final CareBudgetPreview.Scope scope = new CareBudgetPreview.Scope("7", "4", "12");

    @BeforeEach
    void fixture() {
        store = mock(CarePlanRepository.class);
        rules = mock(CareRuleService.class);
        service = new CareBudgetPreviewService(store, rules, CareAiTestData.CLOCK);
        var profile = CarePlanDocuments.object().put("treeCount", "200").put("homogeneousConfirmed", true);
        when(store.profile(12)).thenReturn(Optional.of(Map.of("id", profileId, "snapshot_hash", "a".repeat(64),
                "snapshot", profile.toString())));
        document = CarePlanDocuments.object().set("baselineTotal", amounts("0", "0", "0"));
        cycle = new HashMap<>(Map.of("id", cycleId, "version", 1L, "profile_revision_id", profileId,
                "farm_id", 4L, "zone_id", 12L, "history_epoch", 0L, "reconciled_epoch", 0L,
                "state", "OPEN", "start_date", "2026-01-01", "end_date", "2027-01-01"));
        cycle.put("document", document);
        when(store.cycle(12, false)).thenReturn(Optional.of(cycle));
        var product = CarePlanDocuments.object().put("productCode", "TEST")
                .put("gramsPerTree", "125").put("labelEvidence", "SOFTWARE TEST ONLY");
        product.set("fractions", amounts("0.2", "0.2", "0.15"));
        var task = CarePlanDocuments.object().put("kind", "FERTILIZE").put("scheduledDate", "2026-12-10")
                .put("ruleRevisionId", ruleId.toString()).put("ruleEventId", "TEST-EVENT").put("treeCount", "200")
                .put("totalProductGrams", "25000");
        task.set("products", CareCommandCodec.JSON.createArrayNode().add(product));
        task.set("perTreeNutrients", amounts("25", "25", "18.75"));
        task.set("reservation", amounts("5000", "5000", "3750"));
        draft = CarePlanDocuments.object().put("numeric", true).put("windowStart", "2026-12-07")
                .put("windowEnd", "2026-12-19");
        draft.set("tasks", CareCommandCodec.JSON.createArrayNode().add(task));
        draft.set("reservationTotal", amounts("5000", "5000", "3750"));
        artifact = CarePlanDocuments.object().put("simulationOnly", false);
        artifact.set("ceilingPerTree", amounts("300", "200", "200"));
        String hash = CareCommandCodec.hash("CCP-RULE-1\n" + CareCommandCodec.canonical(artifact));
        when(store.rule(ruleId)).thenReturn(Map.of("id", ruleId, "revision", 1L, "artifact", artifact,
                "artifact_hash", hash, "review_state", "APPROVED", "valid_from", "2026-01-01",
                "valid_until", "2026-12-31"));
        when(rules.requireRead(any(), any(), any())).thenReturn(artifact);
        when(rules.event(any(), any(), any())).thenReturn(CarePlanDocuments.object()
                .set("products", task.get("products")).set("minimumPerTree", amounts("0", "0", "0"))
                .set("maximumPerTree", amounts("30", "30", "30")));
        when(store.effectiveExecutions(cycleId)).thenReturn(List.of());
        when(store.reserved(cycleId)).thenReturn(List.of());
        input = new CareBudgetCandidate(new CareBudgetPreview.Candidate("AI_PROPOSAL", UUID.randomUUID().toString(),
                "1", "b".repeat(64), "c".repeat(64), null), draft, profileId, "a".repeat(64), cycleId,
                1L, 0L, ruleId, hash);
    }

    private static ObjectNode amounts(String n, String p, String k) {
        return CareAiTestData.nutrients(n, p, k);
    }

    private CareBudgetPreview read() {
        return service.inspect(scope, input, null, () -> { });
    }

    @Test
    void adoptionIncludesExistingReservationsWithoutReleasingThem() {
        when(store.reserved(cycleId)).thenReturn(List.of(Map.of("plan_id", UUID.randomUUID(),
                "reservation", amounts("100", "200", "300"))));
        var view = read();
        assertThat(view.status()).isEqualTo("READY");
        assertThat(view.operation()).isEqualTo("ADOPT_DRAFT");
        assertThat(view.totals().releasedByReplacedPlan().n()).isEqualTo("0");
        assertThat(view.totals().projectedTotal()).isEqualTo(new CareBudgetPreview.Amounts("5100", "5200", "4050"));
        var json = CareCommandCodec.JSON.valueToTree(view);
        assertThat(json.size()).isEqualTo(14);
        assertThat(json.at("/totals/candidateTotal")).isEqualTo(amounts("5000", "5000", "3750"));
        assertThat(json.get("replacement").isNull()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"MISSING", "NULL", "-1", "1e3", "0.12345678901234567", "10000000000000000000"})
    void malformedOrMissingCompletedLedgerNeverDefaultsToZero(String value) {
        if ("MISSING".equals(value)) {
            document.remove("baselineTotal");
        } else if ("NULL".equals(value)) {
            document.putNull("baselineTotal");
        } else {
            document.set("baselineTotal", amounts(value, "0", "0"));
        }
        var view = read();
        assertThat(view.status()).isEqualTo("BLOCKED");
        assertThat(view.reason()).isEqualTo("CPB_LEDGER_INCOMPLETE");
        assertThat(view.totals()).isNull();
    }

    @Test
    void missingReservationIsIncompleteNotZero() {
        when(store.reserved(cycleId)).thenReturn(List.of(Map.of("plan_id", UUID.randomUUID(),
                "reservation", CarePlanDocuments.object())));
        assertThat(read().reason()).isEqualTo("CPB_LEDGER_INCOMPLETE");
    }

    @ParameterizedTest
    @ValueSource(strings = {"N", "P2O5", "K2O"})
    void eachNutrientHasIndependentCeiling(String nutrient) {
        var baseline = amounts("0", "0", "0");
        baseline.put(nutrient, "60000");
        document.set("baselineTotal", baseline);
        assertThat(read().reason()).isEqualTo("CPB_BUDGET_EXCEEDED");
    }

    @Test
    void boundMatchingRuleAndProfileIsExplicitlyDifferentFromProspectiveCeiling() {
        document.put("ruleRevisionId", ruleId.toString());
        document.set("ceilingTotal", amounts("60000", "40000", "40000"));
        document.set("frozenProfile", CarePlanDocuments.object().put("treeCount", "200")
                .put("homogeneousConfirmed", true));
        var view = read();
        assertThat(view.status()).isEqualTo("READY");
        assertThat(view.ceilingBasis()).isEqualTo("BOUND_CYCLE");
        assertThat(view.totals().boundCycleCeilingTotal()).isEqualTo(view.totals().ceilingTotal());
        document.set("ceilingTotal", amounts("1", "1", "1"));
        assertThat(read().reason()).isEqualTo("CPB_RULE_MISMATCH");
    }

    @Test
    void profileHistoryAndCurrentCycleVersionChangesBlock() {
        cycle.put("version", 2L);
        assertThat(read().reason()).isEqualTo("CPB_STALE_CONTEXT");
        cycle.put("version", 1L);
        cycle.put("history_epoch", 1L);
        assertThat(read().reason()).isEqualTo("CPB_HISTORY_UNRECONCILED");
        cycle.put("history_epoch", 0L);
        cycle.put("profile_revision_id", UUID.randomUUID());
        assertThat(read().reason()).isEqualTo("CPB_PROFILE_MISMATCH");
    }

    @Test
    void taskOutsideWindowAndRecipeMismatchAreRejected() {
        var task = (ObjectNode) draft.get("tasks").get(0);
        task.put("scheduledDate", "2026-12-20");
        assertThat(read().reason()).isEqualTo("CPB_DATE_NOT_APPLICABLE");
        task.put("scheduledDate", "2026-12-10").put("totalProductGrams", "1");
        assertThat(read().reason()).isEqualTo("CPB_RECIPE_INVALID");
    }

    @Test
    void readLimitIsUnavailableAndSqlFailureEscapesForOuter503() {
        when(store.reserved(cycleId)).thenThrow(
                new ctu.project.duricare.care.planning.exception.CarePlanFailure(409, "CCP_HISTORY_UNRECONCILED"));
        assertThat(read().status()).isEqualTo("UNAVAILABLE");
        assertThat(read().reason()).isEqualTo("CPB_READ_LIMIT");
        doThrow(new DataAccessResourceFailureException("TEST SQL unavailable")).when(store).reserved(cycleId);
        assertThatThrownBy(this::read).isInstanceOf(DataAccessResourceFailureException.class);
    }

    @Test
    void releasedAmountCannotExceedScheduledReservation() {
        var calculator = new CareBudgetCalculator();
        var one = new Nutrients(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE);
        assertThatThrownBy(() -> calculator.calculate(one, Nutrients.ZERO, one, one, one))
                .hasMessage("CPB_LEDGER_INCOMPLETE");
    }

    @Test
    void unknownTechnicalCodeCannotLeakThroughReason() {
        assertThat(CareBudgetPreviewService.reason("CPB_PRIVATE_SQL_DETAIL")).isEqualTo("CPB_RECIPE_INVALID");
    }
}
