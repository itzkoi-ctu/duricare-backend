package ctu.project.duricare.care.planning.ai.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public record CareAiSettings(@Value("${care.ai.enabled:${CROP_CARE_AI_ENABLED:false}}") boolean enabled) {
}
