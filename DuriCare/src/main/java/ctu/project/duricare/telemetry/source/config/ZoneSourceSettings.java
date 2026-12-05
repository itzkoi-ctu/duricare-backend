package ctu.project.duricare.telemetry.source.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import ctu.project.duricare.telemetry.source.exception.ZoneSourceFailure;

@Component
public record ZoneSourceSettings(boolean enabled) {
    public ZoneSourceSettings(@Value("${zone-source.enabled:${ZONE_SOURCE_ENABLED:false}}") boolean enabled) {
        this.enabled = enabled;
    }
    public void requireEnabled() {
        if (!enabled) {
            throw new ZoneSourceFailure(503, "ZS_DISABLED");
        }
    }
}
