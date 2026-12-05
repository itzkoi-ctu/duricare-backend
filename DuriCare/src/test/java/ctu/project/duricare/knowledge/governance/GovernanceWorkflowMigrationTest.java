package ctu.project.duricare.knowledge.governance;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.LinkedHashMap;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.knowledge.governance.exception.GovernanceException;
import ctu.project.duricare.knowledge.governance.repository.GovernanceWorkflowSchema;
import ctu.project.duricare.testing.IsolatedDatabaseTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.filter;

@IsolatedDatabaseTest
class GovernanceWorkflowMigrationTest {
    GovernanceMigrationTest fixture;

    @BeforeEach
    void setup(TestInfo info) throws Exception {
        fixture = new GovernanceMigrationTest();
        fixture.fixture(info);
        fixture.migrate();
        fixture.seed();
    }

    @AfterEach
    void cleanup() throws Exception {
        fixture.cleanup();
    }

    @Test
    void K46_firstAndRepeatedExpansionPreservesExistingDataAndCatalog() throws Exception {
        String before = fixture.records();
        fixture.run("knowledge-gov002.sql");
        var jdbc = new JdbcTemplate(new SingleConnectionDataSource(fixture.db, true));
        var ready = new GovernanceWorkflowSchema(jdbc, fixture.schema);
        ready.requireReady();
        var after = fixture.catalog();
        fixture.run("knowledge-gov002.sql");
        ready.requireReady();
        assertThat(fixture.records()).isEqualTo(before);
        assertThat(fixture.catalog()).isEqualTo(after);
        String filter = "n.nspname=? AND c.relname IN ('knowledge_review_assignment','knowledge_review_decision')";
        var contract = new LinkedHashMap<String, Object>();
        contract.put("columns", jdbc.queryForList(
                "SELECT c.relname AS table_name,a.attname AS name,format_type(a.atttypid,a.atttypmod) AS type,a.attnotnull AS not_null FROM pg_attribute a JOIN pg_class c ON c.oid=a.attrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE "
                        + filter + " AND a.attnum>0 AND NOT a.attisdropped ORDER BY c.relname,a.attnum",
                fixture.schema));
        contract.put("constraints", jdbc.queryForList(
                "SELECT c.relname AS table_name,x.conname AS name,pg_get_constraintdef(x.oid,false) AS definition FROM pg_constraint x JOIN pg_class c ON c.oid=x.conrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE "
                        + filter + " ORDER BY c.relname,x.conname",
                fixture.schema));
        contract.put("indexes", jdbc.queryForList(
                "SELECT c.relname AS table_name,k.relname AS name,pg_get_indexdef(i.indexrelid) AS definition,i.indisunique AS is_unique,i.indisprimary AS is_primary FROM pg_index i JOIN pg_class c ON c.oid=i.indrelid JOIN pg_class k ON k.oid=i.indexrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE "
                        + filter + " ORDER BY c.relname,k.relname",
                fixture.schema));
        contract.put("triggers", jdbc.queryForList(
                "SELECT c.relname AS table_name,t.tgname AS name,t.tgtype AS bits,p.proname AS function,t.tgdeferrable AS deferrable,t.tginitdeferred AS initially_deferred FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace JOIN pg_proc p ON p.oid=t.tgfoid WHERE "
                        + filter + " AND NOT t.tgisinternal ORDER BY c.relname,t.tgname",
                fixture.schema));
        var json = JsonMapper.builder().build().writerWithDefaultPrettyPrinter().writeValueAsString(contract)
                .replace(fixture.schema, "__SCHEMA__");
        var out = Path.of("target/gov-002/catalog-contract.json");
        Files.createDirectories(out.getParent());
        Files.writeString(out, json);
    }

    @ParameterizedTest
    @ValueSource(strings = {"check", "index", "column", "extra_column", "trigger_when", "trigger_disabled",
            "guard_body", "verifier_body", "policy", "inherited", "set_only", "function_set_only", "maintenance"})
    void K46_catalogDriftFailsReadinessAndRepeatAtomically(String fault) throws Exception {
        fixture.run("knowledge-gov002.sql");
        String schema = fixture.schema;
        switch (fault) {
            case "check" -> {
                fixture.sql("ALTER TABLE " + schema + ".knowledge_review_decision DROP CONSTRAINT kg2_decision_values");
                fixture.sql("ALTER TABLE " + schema
                        + ".knowledge_review_decision ADD CONSTRAINT kg2_decision_values CHECK(true)");
            }
            case "index" -> {
                fixture.sql("DROP INDEX " + schema + ".kg2_one_active_assignment");
                fixture.sql("CREATE UNIQUE INDEX kg2_one_active_assignment ON " + schema
                        + ".knowledge_review_assignment(revision_id) WHERE false");
            }
            case "column" -> fixture.sql("ALTER TABLE " + schema
                    + ".knowledge_review_assignment ALTER COLUMN assignment_reason DROP NOT NULL");
            case "extra_column" ->
                fixture.sql("ALTER TABLE " + schema + ".knowledge_review_assignment ADD COLUMN unreviewed text");
            case "trigger_when" -> {
                fixture.sql("DROP TRIGGER kg2_assignment_guard ON " + schema + ".knowledge_review_assignment");
                fixture.sql("CREATE TRIGGER kg2_assignment_guard BEFORE INSERT OR UPDATE OR DELETE ON " + schema
                        + ".knowledge_review_assignment FOR EACH ROW WHEN(false) EXECUTE FUNCTION " + schema
                        + ".kg2_assignment_guard()");
            }
            case "trigger_disabled" -> fixture
                    .sql("ALTER TABLE " + schema + ".knowledge_review_decision DISABLE TRIGGER kg2_decision_immutable");
            case "guard_body" -> fixture.sql("CREATE OR REPLACE FUNCTION " + schema
                    + ".kg2_assignment_guard() RETURNS trigger LANGUAGE plpgsql SET search_path=" + schema
                    + ",pg_catalog,pg_temp AS 'BEGIN RETURN NEW; END'");
            case "verifier_body" -> fixture.sql("CREATE OR REPLACE FUNCTION " + schema
                    + ".kg2_schema_problem() RETURNS text LANGUAGE plpgsql SET search_path=pg_catalog AS 'BEGIN RETURN NULL; END'");
            case "policy" -> fixture.sql("CREATE POLICY unexpected ON " + schema
                    + ".knowledge_review_decision FOR SELECT TO PUBLIC USING(true)");
            case "set_only", "function_set_only", "maintenance" -> {
                fixture.parentRole();
                if (!fault.equals("maintenance")) {
                    fixture.sql("GRANT " + fixture.parent + " TO anon WITH INHERIT FALSE, SET TRUE");
                }
                if (fault.equals("function_set_only")) {
                    fixture.sql("GRANT EXECUTE ON FUNCTION " + schema + ".kg2_assignment_guard() TO " + fixture.parent);
                } else {
                    fixture.sql("GRANT " + (fault.equals("maintenance") ? "MAINTAIN" : "SELECT") + " ON " + schema
                            + ".knowledge_review_decision TO " + fixture.parent);
                }
            }
            case "inherited" -> {
                fixture.parentRole();
                fixture.sql("GRANT SELECT ON " + schema + ".knowledge_review_decision TO " + fixture.parent);
            }
        }
        var ready = new GovernanceWorkflowSchema(new JdbcTemplate(new SingleConnectionDataSource(fixture.db, true)),
                schema);
        assertThatThrownBy(ready::requireReady).isInstanceOfSatisfying(GovernanceException.class,
                e -> assertThat(e.getStatus()).isEqualTo(503));
        var catalog = fixture.catalog();
        var records = fixture.records();
        assertThatThrownBy(() -> fixture.run("knowledge-gov002.sql")).isInstanceOf(SQLException.class);
        assertThat(fixture.catalog()).isEqualTo(catalog);
        assertThat(fixture.records()).isEqualTo(records);
    }

    @Test
    void K46_conflictingExistingTableRollsBackAllNewObjects() throws Exception {
        fixture.sql("CREATE TABLE " + fixture.schema + ".knowledge_review_assignment(id uuid PRIMARY KEY)");
        var before = fixture.catalog();
        var records = fixture.records();
        assertThatThrownBy(() -> fixture.run("knowledge-gov002.sql")).isInstanceOf(SQLException.class);
        assertThat(fixture.catalog()).isEqualTo(before);
        assertThat(fixture.records()).isEqualTo(records);
        assertThat(
                fixture.number("SELECT (to_regclass('" + fixture.schema + ".knowledge_review_decision') IS NULL)::int"))
                .isEqualTo(1);
    }

    @Test
    void K46_untrustedBaselineVerifierNeverExecutes() throws Exception {
        fixture.sql("CREATE OR REPLACE FUNCTION " + fixture.schema
                + ".kg_schema_problem(mode text) RETURNS text LANGUAGE plpgsql SET search_path=pg_catalog AS 'BEGIN RAISE EXCEPTION ''UNTRUSTED_EXECUTION''; END'");
        var before = fixture.catalog();
        assertThatThrownBy(() -> fixture.run("knowledge-gov002.sql")).isInstanceOf(SQLException.class)
                .hasMessageContaining("untrusted baseline verifier");
        assertThat(fixture.catalog()).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void readOnlyPreflightPreservesLegacyAndExpandedFixtures(boolean expanded) throws Exception {
        if (expanded) {
            fixture.run("knowledge-gov002.sql");
        }
        fixture.sql("SELECT set_config('duricare.gov002_schema','" + fixture.schema + "',false)");
        var before = fixture.catalog();
        var records = fixture.records();
        fixture.run("knowledge-gov002-preflight.sql");
        assertThat(fixture.catalog()).isEqualTo(before);
        assertThat(fixture.records()).isEqualTo(records);
    }

    @Test
    void preflightRejectsUnreviewedSchemaIdentifier() throws Exception {
        fixture.sql("SELECT set_config('duricare.gov002_schema','public;DROP SCHEMA public',false)");
        var before = fixture.catalog();
        assertThatThrownBy(() -> fixture.run("knowledge-gov002-preflight.sql")).isInstanceOf(SQLException.class)
                .hasMessageContaining("invalid or missing diagnostic schema");
        assertThat(fixture.catalog()).isEqualTo(before);
    }
}
