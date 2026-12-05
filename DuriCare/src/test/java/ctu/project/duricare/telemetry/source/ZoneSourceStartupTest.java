package ctu.project.duricare.telemetry.source;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;

import ctu.project.duricare.farm.layout.config.FarmVisualSettings;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.config.ZoneSourceSettings;
import ctu.project.duricare.telemetry.source.config.ZoneSourceStartup;
import ctu.project.duricare.telemetry.source.exception.ZoneSourceFailure;
import ctu.project.duricare.telemetry.source.repository.ZoneSourceCatalog;
import ctu.project.duricare.telemetry.source.repository.ZoneSourceDatabase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ZoneSourceStartupTest {
    @Test
    void propertyDefaultOffAndExplicitOptIn() {
        for (boolean on : new boolean[]{false, true}) {
            try (var context = new AnnotationConfigApplicationContext()) {
                if (on) {
                    context.getEnvironment().getPropertySources()
                            .addFirst(new MapPropertySource("test-opt-in", Map.of("zone-source.enabled", "true")));
                }
                context.register(ZoneSourceSettings.class);
                context.refresh();
                assertThat(context.getBean(ZoneSourceSettings.class).enabled()).isEqualTo(on);
            }
        }
    }
    @Test
    void offNeverUsesDatabase() {
        var db = mock(ZoneSourceDatabase.class);
        var catalog = mock(ZoneSourceCatalog.class);
        new ZoneSourceStartup(new ZoneSourceSettings(false), new SourceIdentityProperties(false, false),
                new FarmVisualSettings(false), db, catalog).afterSingletonsInstantiated();
        verifyNoInteractions(db, catalog);
    }
    @Test
    void onRequiresMetadataAndVisualBeforeDatabase() {
        var db = mock(ZoneSourceDatabase.class);
        var catalog = mock(ZoneSourceCatalog.class);
        assertThatThrownBy(
                () -> new ZoneSourceStartup(new ZoneSourceSettings(true), new SourceIdentityProperties(false, false),
                        new FarmVisualSettings(true), db, catalog).afterSingletonsInstantiated())
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(
                () -> new ZoneSourceStartup(new ZoneSourceSettings(true), new SourceIdentityProperties(true, false),
                        new FarmVisualSettings(false), db, catalog).afterSingletonsInstantiated())
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(
                () -> new ZoneSourceStartup(new ZoneSourceSettings(true), new SourceIdentityProperties(true, true),
                        new FarmVisualSettings(true), db, catalog).afterSingletonsInstantiated())
                .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(db, catalog);
    }
    @Test
    void onRejectsLongPoolWaitBeforeCatalog() {
        var db = mock(ZoneSourceDatabase.class);
        var catalog = mock(ZoneSourceCatalog.class);
        doThrow(new ZoneSourceFailure(503, "ZS_SCHEMA_NOT_READY")).when(db).requirePoolBound();
        assertThatThrownBy(
                () -> new ZoneSourceStartup(new ZoneSourceSettings(true), new SourceIdentityProperties(true, false),
                        new FarmVisualSettings(true), db, catalog).afterSingletonsInstantiated())
                .isInstanceOf(ZoneSourceFailure.class);
        verifyNoInteractions(catalog);
    }
}
