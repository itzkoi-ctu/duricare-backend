package ctu.project.DuriCare.device.source;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public record ZoneSourceSettings(boolean enabled) {
    public ZoneSourceSettings(@Value("${zone-source.enabled:${ZONE_SOURCE_ENABLED:false}}") boolean enabled) {
        this.enabled=enabled;
    }
    public void requireEnabled() { if (!enabled) throw new ZoneSourceFailure(503,"ZS_DISABLED"); }
}
