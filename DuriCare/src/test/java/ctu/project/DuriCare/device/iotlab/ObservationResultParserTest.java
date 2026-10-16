package ctu.project.DuriCare.device.iotlab;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

import static org.assertj.core.api.Assertions.*;
import static ctu.project.DuriCare.device.iotlab.ObservationResultParser.*;

class ObservationResultParserTest {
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
    @ValueSource(strings = {"2026-10-11T09:51:10.69Z[UTC]", "2026-10-11T09:00:21.51Z[UTC]", "2026-10-11T11:15:48.888Z[UTC]"})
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
