package ctu.project.duricare.telemetry.source;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import jakarta.persistence.EntityManagerFactory;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;
import ctu.project.duricare.testing.IsolatedDatabaseTest;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Real catalog mutations in a disposable schema; readiness is re-read after every mutation. */
@IsolatedDatabaseTest
class SourceSchemaReadinessTest extends SourceDatabaseFixture {
    static Stream<String> corruptions() {
        var cases = new ArrayList<String>();
        for (var table : List.of("source_provider", "source_node", "source_stream")) {
            for (var trigger : List.of("source_identity_immutable", "source_registry_guard")) {
                cases.add("ALTER TABLE " + table + " DISABLE TRIGGER " + trigger);
            }
        }
        for (var pair : List.of("source_stream:source_stream_guard", "source_assignment:source_assignment_guard",
                "sensor_reading:source_reading_guard", "sensor:source_location_guard", "zone:source_location_guard",
                "iotlab_stream_mapping:iotlab_source_mapping_guard")) {
            var parts = pair.split(":");
            cases.add("ALTER TABLE " + parts[0] + " DISABLE TRIGGER " + parts[1]);
        }
        for (var table : List.of("source_provider", "source_node", "source_stream", "source_assignment")) {
            cases.add("ALTER TABLE " + table + " DISABLE ROW LEVEL SECURITY");
        }
        for (var pair : List.of("source_stream:fk_source_stream_node", "source_stream:uq_iotlab_stream_address",
                "source_assignment:fk_source_assignment_sensor", "source_assignment:fk_source_assignment_zone",
                "sensor_reading:fk_source_reading_assignment", "iotlab_stream_mapping:fk_iotlab_source_stream")) {
            var parts = pair.split(":");
            cases.add("ALTER TABLE " + parts[0] + " DROP CONSTRAINT " + parts[1]);
        }
        cases.add("ALTER TABLE iotlab_stream_mapping ALTER COLUMN expected_sensor_id SET NOT NULL");
        cases.add("ALTER FUNCTION iotlab_source_mapping_guard() SECURITY DEFINER");
        cases.add(
                "CREATE OR REPLACE FUNCTION iotlab_source_mapping_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NEW; END $$");
        // Existing, validated, but wrong definition must also fail.
        cases.add(
                "ALTER TABLE source_stream DROP CONSTRAINT uq_iotlab_stream_address; ALTER TABLE source_stream ADD CONSTRAINT uq_iotlab_stream_address UNIQUE(provider_id,external_id)");
        return cases.stream();
    }

    SourceSchemaCheck check() {
        var emf = mock(EntityManagerFactory.class);
        when(emf.getProperties()).thenReturn(Map.of("hibernate.default_schema", schema));
        return new SourceSchemaCheck(new JdbcTemplate(new SingleConnectionDataSource(db, true)), emf);
    }

    @ParameterizedTest
    @MethodSource("corruptions")
    void everyReadinessPredicateFailsClosedAndRecoversWithoutCache(String mutation) throws Exception {
        expand();
        var check = check();
        check.requireExpanded();
        sql("BEGIN");
        try {
            sql(mutation);
            assertThatThrownBy(check::requireExpanded).hasMessageContaining("SOURCE_SCHEMA_NOT_READY");
        } finally {
            sql("ROLLBACK");
        }
        check.requireExpanded();
    }

    static Stream<Arguments> grants() {
        var cases = new ArrayList<Arguments>();
        for (var role : List.of("anon", "authenticated")) {
            for (var table : List.of("source_provider", "source_node", "source_stream", "source_assignment")) {
                for (var sequence : List.of(false, true)) {
                    cases.add(Arguments.of(role, table, sequence));
                }
            }
        }
        return cases.stream();
    }

    @ParameterizedTest
    @MethodSource("grants")
    void browserTableOrSequenceGrantFailsClosed(String role, String table, boolean sequence) throws Exception {
        expand();
        var check = check();
        check.requireExpanded();
        sql("BEGIN");
        try {
            sql("DO $$ BEGIN IF NOT EXISTS(SELECT 1 FROM pg_roles WHERE rolname='" + role + "') THEN CREATE ROLE "
                    + role + "; END IF; END $$");
            if (sequence) {
                sql("GRANT USAGE ON SEQUENCE " + text("SELECT pg_get_serial_sequence('" + table + "','id')") + " TO "
                        + role);
            } else {
                sql("GRANT SELECT ON " + table + " TO " + role);
            }
            assertThatThrownBy(check::requireExpanded).hasMessageContaining("SOURCE_SCHEMA_NOT_READY");
        } finally {
            sql("ROLLBACK");
        }
        check.requireExpanded();
    }
}
