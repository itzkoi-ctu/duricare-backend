package ctu.project.duricare.care.planning.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public record CarePlanSettings(@Value("${care.plan.enabled:${CROP_CARE_PLAN_ENABLED:false}}") boolean enabled,
        @Value("${care.reminders.enabled:${CROP_CARE_REMINDERS_ENABLED:false}}") boolean remindersEnabled) {
}
