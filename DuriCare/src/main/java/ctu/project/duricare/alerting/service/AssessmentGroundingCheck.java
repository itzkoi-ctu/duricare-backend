package ctu.project.duricare.alerting.service;

import java.math.BigDecimal;
import java.util.stream.Stream;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import ctu.project.duricare.assistant.dto.SensorSnapshot;

/**
 * Operational warning only, not a complete numeric fact checker or save veto.
 */
@Component
@Slf4j
public class AssessmentGroundingCheck {
    public void check(SensorSnapshot actual, String explanation, String modelUsed) {
        if (actual == null) {
            return;
        }
        var values = Stream.of(actual.temperature(), actual.humidity(), actual.soilMoisture())
                .filter(value -> value != null && Double.isFinite(value)).toList();
        if (values.isEmpty()) {
            log.warn("Agent grounding unavailable zone={} modelUsed={} reason=no_sensor_values", actual.zoneCode(),
                    modelUsed);
            return;
        }
        String text = explanation == null ? "" : explanation;
        boolean matches = values.stream().anyMatch(value -> {
            String number = BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
            return text.contains(number) || text.contains(number.replace('.', ','));
        });
        if (!matches) {
            log.warn("Agent grounding mismatch zone={} modelUsed={} reason=no_sensor_value_match actual={}",
                    actual.zoneCode(), modelUsed, actual);
        }
    }
}
