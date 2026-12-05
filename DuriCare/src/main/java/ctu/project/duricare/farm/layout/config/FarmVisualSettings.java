package ctu.project.duricare.farm.layout.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import ctu.project.duricare.farm.layout.exception.FarmVisualFailure;

@Component
public record FarmVisualSettings(boolean enabled) {
    public FarmVisualSettings(@Value("${farm-visual.enabled:${FARM_VIS_ENABLED:false}}") boolean enabled) {
        this.enabled = enabled;
    }
    public void requireEnabled() {
        if (!enabled) {
            throw new FarmVisualFailure(503, "FV_DISABLED");
        }
    }
}
