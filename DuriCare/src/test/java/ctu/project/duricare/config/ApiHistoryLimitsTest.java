package ctu.project.duricare.config;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.BeansException;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.io.ClassPathResource;

import ctu.project.duricare.platform.config.ApiHistoryLimits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApiHistoryLimitsTest {
    ApiHistoryLimits configured(Map<String, Object> environment) throws Exception {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("TEST-env", environment));
            for (var source : new YamlPropertySourceLoader().load("application",
                    new ClassPathResource("application.yml"))) {
                context.getEnvironment().getPropertySources().addLast(source);
            }
            context.register(ApiHistoryLimits.class);
            context.refresh();
            return context.getBean(ApiHistoryLimits.class);
        }
    }

    @Test
    void yamlDefaultsMatchApprovedResponseCaps() throws Exception {
        var limits = configured(Map.of());
        assertThat(limits.getSensorMaxDays()).isEqualTo(30);
        assertThat(limits.getSensorMaxRecords()).isEqualTo(20000);
        assertThat(limits.getConversationMaxRecords()).isEqualTo(100);
        assertThat(limits.getMessageMaxRecords()).isEqualTo(500);
    }

    @Test
    void allFourEnvironmentOverridesAreEffective() throws Exception {
        var limits = configured(Map.of("API_HISTORY_SENSOR_MAX_DAYS", "7", "API_HISTORY_SENSOR_MAX_RECORDS", "17",
                "API_HISTORY_CONVERSATION_MAX_RECORDS", "3", "API_HISTORY_MESSAGE_MAX_RECORDS", "9"));
        assertThat(limits.getSensorMaxDays()).isEqualTo(7);
        assertThat(limits.getSensorMaxRecords()).isEqualTo(17);
        assertThat(limits.getConversationMaxRecords()).isEqualTo(3);
        assertThat(limits.getMessageMaxRecords()).isEqualTo(9);
    }

    @Test
    void nonpositiveLimitsAndSentinelOverflowFailFast() {
        for (int invalid : new int[]{0, -1}) {
            assertThatIllegalArgumentException().isThrownBy(() -> new ApiHistoryLimits(invalid, 2, 2, 2));
        }
        for (int invalid : new int[]{0, -1, Integer.MAX_VALUE}) {
            assertThatIllegalArgumentException().isThrownBy(() -> new ApiHistoryLimits(30, invalid, 2, 2));
            assertThatIllegalArgumentException().isThrownBy(() -> new ApiHistoryLimits(30, 2, invalid, 2));
            assertThatIllegalArgumentException().isThrownBy(() -> new ApiHistoryLimits(30, 2, 2, invalid));
        }
    }

    @Test
    void invalidEnvironmentValueCannotDisableBounding() {
        assertThatThrownBy(() -> configured(Map.of("API_HISTORY_SENSOR_MAX_RECORDS", "0")))
                .hasRootCauseMessage("api.history.sensor-max-records must be positive and less than 2147483647");
        assertThatThrownBy(() -> configured(Map.of("API_HISTORY_MESSAGE_MAX_RECORDS", "invalid")))
                .isInstanceOf(BeansException.class);
    }
}
