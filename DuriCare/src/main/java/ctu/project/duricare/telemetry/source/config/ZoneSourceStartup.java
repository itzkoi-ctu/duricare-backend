package ctu.project.duricare.telemetry.source.config;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.stereotype.Component;

import ctu.project.duricare.farm.layout.config.FarmVisualSettings;
import ctu.project.duricare.telemetry.source.repository.ZoneSourceCatalog;
import ctu.project.duricare.telemetry.source.repository.ZoneSourceDatabase;

@Component
@RequiredArgsConstructor
public final class ZoneSourceStartup implements SmartInitializingSingleton {
    private final ZoneSourceSettings settings;
    private final SourceIdentityProperties source;
    private final FarmVisualSettings visual;
    private final ZoneSourceDatabase db;
    private final ZoneSourceCatalog catalog;
    @Override
    public void afterSingletonsInstantiated() {
        if (!settings.enabled()) {
            return;
        }
        if (!source.metadataEnabled() || source.scopedWriterEnabled() || !visual.enabled()) {
            throw new IllegalStateException("ZS_CONFIGURATION_NOT_READY");
        }
        db.requirePoolBound();
        db.transaction(true, () -> {
            catalog.requireReady();
            return null;
        });
    }
}
