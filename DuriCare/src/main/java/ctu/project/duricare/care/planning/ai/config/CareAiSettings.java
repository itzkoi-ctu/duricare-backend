package ctu.project.duricare.care.planning.ai.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public record CareAiSettings(
        @Value("${care.ai.enabled:${CROP_CARE_AI_ENABLED:false}}") boolean enabled,
        @Value("${care.ai.max-actor-jobs-per-utc-day:${CROP_CARE_AI_MAX_ACTOR_JOBS_PER_UTC_DAY:5}}")
        int maxActorJobsPerUtcDay) {

    @Autowired
    public CareAiSettings {
        if (maxActorJobsPerUtcDay < 1 || maxActorJobsPerUtcDay > 50) {
            throw new IllegalArgumentException("Care AI actor daily limit must be between 1 and 50");
        }
    }

    public CareAiSettings(boolean enabled) {
        this(enabled, 5);
    }
}
