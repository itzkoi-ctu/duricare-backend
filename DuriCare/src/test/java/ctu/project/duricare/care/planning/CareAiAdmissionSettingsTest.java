package ctu.project.duricare.care.planning;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;

import ctu.project.duricare.care.planning.ai.config.CareAiSettings;
import ctu.project.duricare.care.planning.ai.service.CareAiContextCollector;
import ctu.project.duricare.care.planning.ai.service.CareAiFailure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CareAiAdmissionSettingsTest {
    private AnnotationConfigApplicationContext start(Map<String, Object> properties) {
        var context = new AnnotationConfigApplicationContext();
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("isolated", properties));
        context.register(CareAiSettings.class);
        try {
            context.refresh();
            return context;
        } catch (RuntimeException failure) {
            context.close();
            throw failure;
        }
    }

    @Test
    void defaultAndExistingBooleanConstructorKeepFiveAdmissions() {
        try (var context = start(Map.of())) {
            assertThat(context.getBean(CareAiSettings.class).maxActorJobsPerUtcDay()).isEqualTo(5);
            assertThat(new CareAiSettings(false).maxActorJobsPerUtcDay()).isEqualTo(5);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 6, 50})
    void environmentLimitBindsThroughSpring(int limit) {
        try (var context = start(Map.of("CROP_CARE_AI_MAX_ACTOR_JOBS_PER_UTC_DAY", limit))) {
            assertThat(context.getBean(CareAiSettings.class).maxActorJobsPerUtcDay()).isEqualTo(limit);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 51})
    void outOfRangeConfigurationStopsStartup(int limit) {
        assertThatThrownBy(() -> start(Map.of("CROP_CARE_AI_MAX_ACTOR_JOBS_PER_UTC_DAY", limit)))
                .hasStackTraceContaining("Care AI actor daily limit must be between 1 and 50");
    }

    @Test
    void propertyOverrideHasPrecedenceOverEnvironmentAlias() {
        try (var context = start(Map.of("CROP_CARE_AI_MAX_ACTOR_JOBS_PER_UTC_DAY", 6,
                "care.ai.max-actor-jobs-per-utc-day", 7))) {
            assertThat(context.getBean(CareAiSettings.class).maxActorJobsPerUtcDay()).isEqualTo(7);
        }
    }

    @Test
    void lowerCycleBoundaryRejectsOnlyDatesBeforeStart() {
        var cycle = Map.<String, Object>of("start_date", "2026-12-09", "end_date", "2026-12-20");
        var request = CareAiTestData.request("fixture", "1");
        request.put("windowStart", "2026-12-08").put("windowEnd", "2026-12-15");
        assertThatThrownBy(() -> CareAiContextCollector.requireCycleWindow(request, cycle))
                .isInstanceOf(CareAiFailure.class).hasMessageContaining("CCPA_WINDOW_OUTSIDE_CYCLE");
        request.put("windowStart", "2026-12-09").put("windowEnd", "2026-12-19");
        CareAiContextCollector.requireCycleWindow(request, cycle);
    }
}
