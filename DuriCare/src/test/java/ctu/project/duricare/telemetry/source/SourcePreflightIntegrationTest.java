package ctu.project.duricare.telemetry.source;

import java.nio.charset.StandardCharsets;
import java.sql.SQLWarning;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import ctu.project.duricare.testing.IsolatedDatabaseTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@IsolatedDatabaseTest
class SourcePreflightIntegrationTest extends SourceDatabaseFixture {
    String diagnostics() throws Exception {
        return new String(getClass().getResourceAsStream("/db/iot-004-preflight.sql").readAllBytes(),
                StandardCharsets.UTF_8);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void diagnosticProcedureIsReadOnlyOnLegacyAndExpandedFixtures(boolean expanded) throws Exception {
        if (expanded) {
            expand();
            registry();
        }
        var inspector = new SourceSchemaStartupIntegrationTest();
        inspector.db = db;
        inspector.schema = schema;
        var catalog = inspector.catalog();
        var rows = originals();
        var checkpoints = text("select to_jsonb(m)::text from iotlab_stream_mapping m");
        try (var set = db.prepareStatement("select set_config('duricare.preflight_schema',?,false)")) {
            set.setString(1, schema);
            set.execute();
        }
        StringBuilder notices = new StringBuilder();
        try (var s = db.createStatement()) {
            s.execute(diagnostics());
            for (SQLWarning w = s.getWarnings(); w != null; w = w.getNextWarning()) {
                notices.append(w.getMessage()).append('\n');
            }
        }
        assertThat(notices.toString()).contains("duplicate_sensor_groups=0", "iotlab_mapping_progress_orphans=0",
                "inconsistent_pending_windows=0");
        if (expanded) {
            assertThat(notices.toString()).contains("active_invalid_iotlab_expected_ids=0");
        }
        assertThat(inspector.catalog()).isEqualTo(catalog);
        assertThat(originals()).isEqualTo(rows);
        assertThat(text("select to_jsonb(m)::text from iotlab_stream_mapping m")).isEqualTo(checkpoints);
    }

    @Test
    void unreviewedSchemaIdentifierIsRejectedWithoutExecutingIt() throws Exception {
        var rows = originals();
        try (var set = db.prepareStatement("select set_config('duricare.preflight_schema',?,false)")) {
            set.setString(1, "public;DROP TABLE sensor");
            set.execute();
        }
        assertThatThrownBy(() -> sql(diagnostics()))
                .hasMessageContaining("IOT004_PREFLIGHT_REQUIRES_EXPLICIT_EXISTING_SCHEMA");
        sql("ROLLBACK");
        assertThat(originals()).isEqualTo(rows);
    }
}
