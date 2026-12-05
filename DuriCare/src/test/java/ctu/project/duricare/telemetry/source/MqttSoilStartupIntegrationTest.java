package ctu.project.duricare.telemetry.source;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import ctu.project.duricare.farm.layout.config.FarmVisualSettings;
import ctu.project.duricare.telemetry.mqtt.config.MqttSoilSettings;
import ctu.project.duricare.telemetry.mqtt.repository.MqttSoilCatalog;
import ctu.project.duricare.telemetry.mqtt.repository.MqttSoilRepository;
import ctu.project.duricare.telemetry.mqtt.service.MqttSoilPolicy;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.config.ZoneSourceSettings;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;
import ctu.project.duricare.telemetry.source.repository.ZoneSourceCatalog;
import ctu.project.duricare.telemetry.source.repository.ZoneSourceDatabase;
import ctu.project.duricare.testing.TestDatabaseGuard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Isolated Spring lifecycle and actual PostgreSQL catalog, not a deployed image test. */
@ExtendWith(TestDatabaseGuard.class)
class MqttSoilStartupIntegrationTest extends SourceDatabaseFixture {
    SourceSchemaCheck source() {
        var source = mock(SourceSchemaCheck.class);
        when(source.schema()).thenReturn(schema);
        when(source.legacyUniquePresent()).thenReturn(true);
        return source;
    }

    MqttSoilRepository repository() {
        return new MqttSoilRepository(new JdbcTemplate(new SingleConnectionDataSource(db, true)), source());
    }

    @Test
    void offBeforeAndAfterExpansionStartsWithoutNewCatalogAccessOrDdl() throws Exception {
        expand();
        for (boolean expanded : new boolean[]{false, true}) {
            if (expanded) {
                sql("SET duricare.mqtt_soil_expansion='EXPLICITLY_APPROVED'");
                script("mqtt-soil-expand.sql");
            }
            var catalog = mock(MqttSoilCatalog.class);
            var repository = mock(MqttSoilRepository.class);
            var database = mock(ZoneSourceDatabase.class);
            var zsCatalog = mock(ZoneSourceCatalog.class);
            var connected = new AtomicInteger();
            try (var context = new AnnotationConfigApplicationContext()) {
                context.registerBean("mqttSoilPolicy", MqttSoilPolicy.class, () -> new MqttSoilPolicy(
                        new MqttSoilSettings(false), new SourceIdentityProperties(false, false),
                        new ZoneSourceSettings(false), new FarmVisualSettings(false), catalog, repository,
                        database, zsCatalog));
                context.registerBean("testTransport", Object.class, () -> {
                    context.getBean("mqttSoilPolicy"); connected.incrementAndGet(); return new Object();
                }, bd -> bd.setDependsOn("mqttSoilPolicy"));
                context.refresh();
                assertThat(connected.get()).isEqualTo(1);
            }
            verifyNoInteractions(catalog, repository, database, zsCatalog);
            assertThat(number("SELECT count(*) FROM information_schema.columns WHERE table_schema='" + schema
                    + "' AND column_name='data_basis'")).isEqualTo(expanded ? 2 : 0);
        }
    }

    @Test
    void onBeforeExpansionFailsBeforeDependentTransportAndDoesNotApplyDdl() throws Exception {
        expand();
        var repo = repository();
        var connected = new AtomicInteger();
        try (var context = new AnnotationConfigApplicationContext()) {
            context.registerBean("mqttSoilPolicy", MqttSoilPolicy.class, () -> new MqttSoilPolicy(
                    new MqttSoilSettings(true), new SourceIdentityProperties(true, false),
                    new ZoneSourceSettings(true), new FarmVisualSettings(true),
                    new MqttSoilCatalog(repo, source()), repo, mock(ZoneSourceDatabase.class),
                    mock(ZoneSourceCatalog.class)));
            context.registerBean("testTransport", Object.class, () -> {
                connected.incrementAndGet(); return new Object();
            }, bd -> bd.setDependsOn("mqttSoilPolicy"));
            assertThatThrownBy(context::refresh).hasStackTraceContaining("MS_SCHEMA_NOT_READY");
        }
        assertThat(connected.get()).isZero();
        assertThat(number("SELECT count(*) FROM information_schema.columns WHERE table_schema='" + schema
                + "' AND column_name='data_basis'")).isZero();
    }

    @Test
    void migrationWrongArchivedGuardAbortsBeforeAnyNewColumn() throws Exception {
        expand();
        sql("CREATE OR REPLACE FUNCTION source_registry_guard() RETURNS trigger LANGUAGE plpgsql AS $$BEGIN RETURN NEW; END$$");
        sql("SET duricare.mqtt_soil_expansion='EXPLICITLY_APPROVED'");
        String rows = originals();
        assertThatThrownBy(() -> script("mqtt-soil-expand.sql")).hasMessageContaining("MS_BASE_FUNCTION_DRIFT");
        assertThat(number("SELECT count(*) FROM information_schema.columns WHERE table_schema='" + schema
                + "' AND column_name='data_basis'")).isZero();
        assertThat(originals()).isEqualTo(rows);
    }

    @Test
    void lockTimeoutRollsBackWholeExpansionAndRetainsOriginals() throws Exception {
        expand();
        String rows = originals();
        try (var blocker = TestDatabaseGuard.connection()) {
            blocker.setAutoCommit(false);
            blocker.createStatement().execute("LOCK TABLE " + schema + ".sensor_reading IN ACCESS EXCLUSIVE MODE");
            sql("SET duricare.mqtt_soil_expansion='EXPLICITLY_APPROVED'");
            assertThatThrownBy(() -> script("mqtt-soil-expand.sql")).hasMessageContaining("lock timeout");
            blocker.rollback();
        }
        assertThat(number("SELECT count(*) FROM information_schema.columns WHERE table_schema='" + schema
                + "' AND column_name='data_basis'")).isZero();
        assertThat(originals()).isEqualTo(rows);
    }

    @Test
    void readinessRejectsChangedDefaultAndDisabledTrigger() throws Exception {
        expand();
        sql("SET duricare.mqtt_soil_expansion='EXPLICITLY_APPROVED'");
        script("mqtt-soil-expand.sql");
        var catalog = new MqttSoilCatalog(repository(), source());
        catalog.requireReady();
        sql("ALTER TABLE source_stream ALTER COLUMN data_basis SET DEFAULT 'SYNTHETIC_TEST'");
        assertThatThrownBy(catalog::requireReady).hasMessage("MS_SCHEMA_NOT_READY");
        sql("ALTER TABLE source_stream ALTER COLUMN data_basis SET DEFAULT 'UNSPECIFIED'");
        catalog.requireReady();
        sql("ALTER TABLE sensor DISABLE TRIGGER ms_sensor_unit_guard");
        assertThatThrownBy(catalog::requireReady).hasMessage("MS_SCHEMA_NOT_READY");
    }
}
