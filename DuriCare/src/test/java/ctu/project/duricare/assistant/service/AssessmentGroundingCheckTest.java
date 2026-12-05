package ctu.project.duricare.assistant.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import ctu.project.duricare.alerting.service.AssessmentGroundingCheck;
import ctu.project.duricare.assistant.dto.SensorSnapshot;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class AssessmentGroundingCheckTest {
    private final AssessmentGroundingCheck check = new AssessmentGroundingCheck();
    private final SensorSnapshot actual = new SensorSnapshot(30.7, 64.5, 100.0, "zoneA");

    @Test
    void inventedNumbersProduceWarningWithoutThrowing(CapturedOutput output) {
        check.check(actual, "Đất 35%, nhiệt độ 28°C, độ ẩm 75%", "gemini/test");
        assertThat(output).contains("WARN", "reason=no_sensor_value_match", "zone=zoneA", "soilMoisture=100.0");
    }

    @Test
    void integerAndVietnameseDecimalFormattingAreRecognized(CapturedOutput output) {
        check.check(actual, "Đất 100%", "gemini/test");
        check.check(actual, "Nhiệt độ 30,7°C", "gemini/test");
        assertThat(output).doesNotContain("grounding mismatch");
    }
}
