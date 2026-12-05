package ctu.project.duricare.telemetry.iotlab.sample.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public record SampleSettings(boolean enabled, boolean farmVisualEnabled) {
    public SampleSettings(
            @Value("${iotlab.targeted-sync.enabled:${IOTLAB_TARGETED_SYNC_ENABLED:false}}") boolean enabled,
            @Value("${farm-visual.enabled:${FARM_VIS_ENABLED:false}}") boolean farmVisualEnabled) {
        this.enabled = enabled;
        this.farmVisualEnabled = farmVisualEnabled;
    }
}
