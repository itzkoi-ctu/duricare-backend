package ctu.project.duricare.telemetry.iotlab;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static ctu.project.duricare.telemetry.iotlab.client.ObservationResultParser.Classification;
import static ctu.project.duricare.telemetry.iotlab.client.ObservationResultParser.Result;
import static ctu.project.duricare.telemetry.iotlab.client.ObservationResultParser.matchesUnit;
import static ctu.project.duricare.telemetry.iotlab.client.ObservationResultParser.parse;
import static ctu.project.duricare.telemetry.iotlab.client.ObservationResultParser.timestamp;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ObservationResultParserTest {
    @Test
    void unitlessPhAcceptedOnlyWithNoneAndLiteralNoneIsNotAUnit() {
        assertThat(parse("9")).isEqualTo(new Result(Classification.NUMERIC, 9.0, ""));
        assertThat(matchesUnit(parse("9").unit(), "NONE")).isTrue();
        for (String unit : new String[]{null, "", "pH", "mg/kg"}) {
            assertThat(matchesUnit(parse("9").unit(), unit)).isFalse();
        }
        assertThat(matchesUnit("NONE", "NONE")).isFalse();
        assertThat(matchesUnit("mg/kg", "NONE")).isFalse();
    }

    @Test
    void chemistryFormatsPreserveUnitsAndMgKgMismatchIsNotConverted() {
        assertThat(parse("155 mg/kg")).isEqualTo(new Result(Classification.NUMERIC, 155.0, "mg/kg"));
        assertThat(parse("122.5 µS/cm")).isEqualTo(new Result(Classification.NUMERIC, 122.5, "µS/cm"));
        assertThat(matchesUnit("mg/kg", "mg/kg")).isTrue();
        assertThat(matchesUnit("mg/kg", "g/kg")).isFalse();
        assertThat(matchesUnit("µS/cm", "mS/cm")).isFalse();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"26.4 °C|26.4|°C", "89.9 %RH|89.9|%RH", "0.347578 kPa|0.347578|kPa",
            "100.6 KPa|100.6|KPa", "0 mm/minute|0|mm/minute", "0.8 m/s|0.8|m/s", "4.191 V|4.191|V"})
    void parsesEveryObservedNumericFormat(String input, double value, String unit) {
        assertThat(parse(input)).isEqualTo(new Result(Classification.NUMERIC, value, unit));
    }

    @Test
    void classifiesNonNumericDirection() {
        assertThat(parse("Southeast").classification()).isEqualTo(Classification.NON_NUMERIC);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "26.4.3 °C", "--2 V", "1e999 V", "NaN", "Infinity", "12 34", "26.4°C", "{}"})
    void rejectsMalformedValues(String input) {
        assertThat(parse(input).classification()).isEqualTo(Classification.MALFORMED);
    }

    @Test
    void normalizesCaseAndWhitespaceWithoutConvertingPhysicalUnits() {
        assertThat(matchesUnit(" KPa ", "kPa")).isTrue();
        assertThat(matchesUnit(" %RH ", "%rh")).isTrue();
        assertThat(matchesUnit("Pa", "kPa")).isFalse();
        assertThat(matchesUnit("°C", "°F")).isFalse();
        assertThat(matchesUnit("m/s", "m / s")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-10-11T09:51:10.69Z[UTC]", "2026-10-11T09:00:21.51Z[UTC]",
            "2026-10-11T11:15:48.888Z[UTC]"})
    void preservesAllObservedTimestampFractions(String value) {
        assertThat(timestamp(value)).isEqualTo(Instant.parse(value.replace("[UTC]", "")));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"today", "2026-99-11T09:51:10Z[UTC]"})
    void rejectsMalformedTimestamps(String value) {
        assertThatThrownBy(() -> timestamp(value)).hasMessage("OBSERVATION_TIMESTAMP_INVALID");
    }
}
