package ctu.project.DuriCare.device.source;

import ctu.project.DuriCare.device.farmvisual.FarmVisualSettings;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.stereotype.Component;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public final class ZoneSourceStartup implements SmartInitializingSingleton {
    private final ZoneSourceSettings settings;
    private final SourceIdentityProperties source;
    private final FarmVisualSettings visual;
    private final ZoneSourceDatabase db;
    private final ZoneSourceCatalog catalog;
    @Override public void afterSingletonsInstantiated() {
        if(!settings.enabled())return;
        if(!source.metadataEnabled()||source.scopedWriterEnabled()||!visual.enabled())throw new IllegalStateException("ZS_CONFIGURATION_NOT_READY");
        db.requirePoolBound();
        db.transaction(true,()->{catalog.requireReady();return null;});
    }
}
