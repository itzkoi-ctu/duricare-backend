package ctu.project.duricare.care.planning;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import ctu.project.duricare.care.planning.dto.Nutrients;
import ctu.project.duricare.care.planning.service.CareCursor;
import ctu.project.duricare.care.planning.service.CareValue;
import ctu.project.duricare.care.planning.service.FertilizerDoseCalculator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CarePlanValueTest {
    @ParameterizedTest
    @ValueSource(strings = {"01", "+1", "1e3", "NaN", "Infinity", "-0.1", "0.123456789"})
    void rejectsMalformedAmount(String value) {
        assertThatThrownBy(() -> CareValue.amount(value)).hasMessage("CCP_INVALID_REQUEST");
    }

    @ParameterizedTest
    @ValueSource(strings = {"01", "+1", "1e3", "1.0", "9223372036854775808", "-1"})
    void rejectsVersion(String value) {
        assertThatThrownBy(() -> CareValue.decimal(value, "version", true)).hasMessage("CCP_INVALID_REQUEST");
    }

    @Test
    void exactLargeIntegerAndOverflow() {
        assertThat(CareValue.decimal("9007199254740993", "id", false)).isEqualTo(9007199254740993L);
        assertThatThrownBy(() -> CareValue.next(Long.MAX_VALUE)).hasMessage("CCP_VERSION_EXHAUSTED");
    }

    @Test
    void productAndAllThreeNutrientsOnExplicitTreeCount() {
        var calculator = new FertilizerDoseCalculator();
        var fractions = new Nutrients(new BigDecimal("0.2"), new BigDecimal("0.1"), new BigDecimal("0.1"));
        var result = calculator.calculate(
                List.of(new FertilizerDoseCalculator.Product("TEST-NPK", new BigDecimal("100"), fractions)), 10);
        assertThat(result.totalProductGrams()).isEqualByComparingTo("1000");
        assertThat(result.perTree().n()).isEqualByComparingTo("20");
        assertThat(result.total().p2o5()).isEqualByComparingTo("100");
        assertThat(
                result.perTree().exceeds(new Nutrients(new BigDecimal("20"), new BigDecimal("5"), new BigDecimal("5"))))
                .isTrue();
    }

    @Test
    void reservationsShareCycleAndCannotReplenish() {
        var calculator = new FertilizerDoseCalculator();
        assertThatThrownBy(() -> calculator.requireBudget(n("40"), n("50"), n("20"), n("100")))
                .hasMessage("CCP_BUDGET_EXCEEDED");
        calculator.requireBudget(n("40"), n("50"), n("10"), n("100"));
    }

    @Test
    void roundsProductDownAndKeepsPreciseContributions() {
        var calculator = new FertilizerDoseCalculator();
        assertThat(calculator.singleProductMass(BigDecimal.ONE, new BigDecimal("0.3")))
                .isEqualByComparingTo("3.33333333");
        var result = calculator
                .calculate(List.of(new FertilizerDoseCalculator.Product("TEST-PRECISE", new BigDecimal("0.12345678"),
                        new Nutrients(new BigDecimal("0.12345678"), BigDecimal.ZERO, BigDecimal.ZERO))), 1);
        assertThat(result.perTree().n()).isEqualByComparingTo("0.0152415765279684");
    }

    @Test
    void rejectsAmbiguousUnicodeAndUppercaseUuid() {
        assertThatThrownBy(() -> CareValue.text(" e", "text", 5)).hasMessage("CCP_INVALID_REQUEST");
        assertThatThrownBy(() -> CareValue.text("e\u0301", "text", 5)).hasMessage("CCP_INVALID_REQUEST");
        assertThatThrownBy(() -> CareValue.text("\uD800", "text", 5)).hasMessage("CCP_INVALID_REQUEST");
        assertThatThrownBy(() -> CareValue.uuid("AAAAAAAA-AAAA-4AAA-8AAA-AAAAAAAAAAAA"))
                .hasMessage("CCP_INVALID_REQUEST");
    }

    @Test
    void cursorCannotBeReusedForDifferentFarmZoneOrResource() {
        var id = UUID.randomUUID();
        String cursor = CareCursor.encode("plans", 4, 12, id);
        assertThat(CareCursor.decode(cursor, "plans", 4, 12)).isEqualTo(id);
        assertThatThrownBy(() -> CareCursor.decode(cursor, "plans", 5, 12)).hasMessage("CCP_INVALID_REQUEST");
        assertThatThrownBy(() -> CareCursor.decode(cursor, "tasks", 4, 12)).hasMessage("CCP_INVALID_REQUEST");
    }

    private static Nutrients n(String value) {
        return new Nutrients(new BigDecimal(value), BigDecimal.ZERO, BigDecimal.ZERO);
    }
}
