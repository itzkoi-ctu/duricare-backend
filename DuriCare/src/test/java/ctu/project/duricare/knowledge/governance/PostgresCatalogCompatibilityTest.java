package ctu.project.duricare.knowledge.governance;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import ctu.project.duricare.knowledge.catalog.repository.OriginSchema;
import ctu.project.duricare.knowledge.governance.exception.GovernanceException;
import ctu.project.duricare.knowledge.governance.repository.GovernanceSchemaCheck;
import ctu.project.duricare.knowledge.governance.repository.GovernanceWorkflowSchema;
import ctu.project.duricare.knowledge.publication.exception.PublicationException;
import ctu.project.duricare.knowledge.publication.repository.PublicationSchema;
import ctu.project.duricare.testing.IsolatedDatabaseTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Synthetic PG fixture only; no application startup or external services. */
@IsolatedDatabaseTest
class PostgresCatalogCompatibilityTest {
    static GovernanceMigrationTest fixture;
    static JdbcTemplate jdbc;
    static Map<String, String> legacy;

    static String script(String file) throws Exception {
        return new String(
                Objects.requireNonNull(PostgresCatalogCompatibilityTest.class.getResourceAsStream("/db/" + file))
                        .readAllBytes(),
                StandardCharsets.UTF_8).replace("\r\n", "\n").replace("__SCHEMA__", fixture.schema);
    }

    static Map<String, String> bodies() {
        return jdbc.query(
                "SELECT proname,prosrc FROM pg_proc WHERE pronamespace=?::regnamespace AND proname IN ('korg_schema_problem','korg2_schema_problem') ORDER BY proname",
                r -> {
                    Map<String, String> result = new TreeMap<>();
                    while (r.next()) {
                        result.put(r.getString(1), r.getString(2));
                    }
                    return result;
                }, fixture.schema);
    }

    static void ready() {
        OriginSchema.require(jdbc, fixture.schema);
        new GovernanceSchemaCheck(jdbc, fixture.schema).requireReady();
        new GovernanceWorkflowSchema(jdbc, fixture.schema).requireReady();
        new PublicationSchema(jdbc, fixture.schema, false).requireWorkerReady();
    }

    @BeforeAll
    static void setup(TestInfo info) throws Exception {
        fixture = new GovernanceMigrationTest();
        fixture.fixture(info);
        fixture.migrate();
        for (String name : List.of("knowledge-gov002.sql", "knowledge-publication-foundation.sql",
                "knowledge-publication-worker.sql", "knowledge-origin-expand.sql", "knowledge-origin-verifiers.sql")) {
            fixture.run(name);
        }
        jdbc = new JdbcTemplate(new SingleConnectionDataSource(fixture.db, true));
        legacy = bodies();
        ready(); // New binary continues accepting the old, reviewed verifier.
        fixture.run("postgres-catalog-compat-expand.sql");
        ready();
    }

    @AfterAll
    static void cleanup() throws Exception {
        if (fixture != null) {
            fixture.cleanup();
        }
    }

    @Test
    void compatibleMigrationIsIdempotentAndRollbackRestoresExactLegacyBodies() throws Exception {
        Map<String, String> compatible = bodies();
        fixture.run("postgres-catalog-compat-expand.sql");
        assertThat(bodies()).isEqualTo(compatible);
        ready();
        fixture.run("postgres-catalog-compat-rollback.sql");
        assertThat(bodies()).isEqualTo(legacy);
        ready();
        fixture.run("postgres-catalog-compat-expand.sql");
        assertThat(bodies()).isEqualTo(compatible);
        ready();
    }

    @Test
    void dumpStyleConstraintAndIndexReparsePreservesReadinessAndRows() throws Exception {
        String rows = fixture.records();
        var constraints = jdbc.queryForList(
                "SELECT c.relname table_name,k.conname name,pg_get_constraintdef(k.oid,false) definition FROM pg_constraint k JOIN pg_class c ON c.oid=k.conrelid WHERE c.relnamespace=?::regnamespace AND k.contype='c' ORDER BY c.relname,k.conname",
                fixture.schema);
        var indexes = jdbc.queryForList(
                "SELECT k.relname name,pg_get_indexdef(i.indexrelid) definition FROM pg_index i JOIN pg_class c ON c.oid=i.indrelid JOIN pg_class k ON k.oid=i.indexrelid WHERE c.relnamespace=?::regnamespace AND i.indpred IS NOT NULL",
                fixture.schema);
        fixture.db.setAutoCommit(false);
        try {
            String before = fixture.catalog();
            for (var c : constraints) {
                String table = fixture.schema + "." + c.get("table_name"), name = c.get("name").toString();
                jdbc.execute("ALTER TABLE " + table + " DROP CONSTRAINT " + name);
                jdbc.execute("ALTER TABLE " + table + " ADD CONSTRAINT " + name + " " + c.get("definition"));
            }
            for (var i : indexes) {
                jdbc.execute("DROP INDEX " + fixture.schema + "." + i.get("name"));
                jdbc.execute(i.get("definition").toString());
            }
            assertThat(fixture.catalog()).isNotEqualTo(before); // Regression must exercise a real changed deparse.
            ready();
            assertThat(fixture.records()).isEqualTo(rows);
            assertThat(jdbc.queryForObject("SELECT " + fixture.schema + ".korg_schema_problem('ready')", String.class))
                    .isNull();
            assertThat(jdbc.queryForObject("SELECT " + fixture.schema + ".korg2_schema_problem()", String.class))
                    .isNull();
        } finally {
            fixture.db.rollback();
            fixture.db.setAutoCommit(true);
        }
        ready();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ALTER TABLE @.knowledge_source DISABLE ROW LEVEL SECURITY",
            "ALTER TABLE @.knowledge_source FORCE ROW LEVEL SECURITY",
            "CREATE ROLE pgcat_wrong_owner NOLOGIN; GRANT pgcat_wrong_owner TO CURRENT_USER WITH SET TRUE; GRANT USAGE,CREATE ON SCHEMA @ TO pgcat_wrong_owner; ALTER TABLE @.knowledge_source OWNER TO pgcat_wrong_owner",
            "ALTER FUNCTION @.korg_schema_problem(text) STRICT",
            "CREATE TRIGGER pgcat_extra BEFORE UPDATE ON @.knowledge_source FOR EACH ROW EXECUTE FUNCTION @.kg_immutable()",
            "ALTER TABLE @.knowledge_review_assignment DROP CONSTRAINT kg2_assignment_state; ALTER TABLE @.knowledge_review_assignment ADD CONSTRAINT kg2_assignment_state CHECK(status IN ('ACTIVE','UNREVIEWED'))",
            "ALTER TABLE @.knowledge_revision_origin DISABLE ROW LEVEL SECURITY",
            "ALTER TABLE @.knowledge_source_revision DISABLE TRIGGER korg_revision_required",
            "ALTER TABLE @.knowledge_revision_origin DISABLE TRIGGER korg_revision_guard",
            "ALTER TABLE @.knowledge_source ALTER COLUMN version DROP NOT NULL",
            "ALTER TABLE @.knowledge_source ALTER COLUMN version TYPE integer",
            "ALTER TABLE @.knowledge_review_assignment DROP CONSTRAINT kg2_assignment_state",
            "ALTER TABLE @.knowledge_chunk_revision DROP CONSTRAINT kg_chunk_values", "DROP INDEX @.kp_one_live_job",
            "DROP INDEX @.kg_one_active_revision",
            "CREATE UNIQUE INDEX unexpected_unique ON @.knowledge_source_revision(metadata)",
            "CREATE POLICY unexpected_policy ON @.knowledge_source USING(true)",
            "GRANT SELECT ON @.knowledge_source TO PUBLIC", "GRANT SELECT ON @.knowledge_revision_origin TO PUBLIC",
            "GRANT EXECUTE ON FUNCTION @.korg_schema_problem(text) TO PUBLIC",
            "ALTER TABLE @.knowledge_source ADD CONSTRAINT unexpected_check CHECK (version<99)",
            "ALTER TABLE @.app_user DROP CONSTRAINT ck_app_user_role_farm; ALTER TABLE @.app_user ADD CONSTRAINT ck_app_user_role_farm CHECK(role IN ('ADMIN','EXPERT','OWNER','OBSERVER'))",
            "DROP INDEX @.kp_one_live_job; CREATE UNIQUE INDEX kp_one_live_job ON @.knowledge_publication_job(publication_id) WHERE status IN ('QUEUED','RUNNING')",
            "DROP INDEX @.kp_one_live_job; CREATE INDEX kp_one_live_job ON @.knowledge_publication_job(publication_id) WHERE status IN ('QUEUED','RUNNING','RETRY_WAIT','WAITING_GATE')",
            "DROP INDEX @.kp_one_live_job; CREATE UNIQUE INDEX kp_one_live_job ON @.knowledge_publication_job((publication_id::text) COLLATE \"C\") WHERE status IN ('QUEUED','RUNNING','RETRY_WAIT','WAITING_GATE')"})
    void rejectsSecurityOrSemanticDrift(String change) throws Exception {
        fixture.db.setAutoCommit(false);
        try {
            jdbc.execute(change.replace("@", fixture.schema));
            assertThatThrownBy(PostgresCatalogCompatibilityTest::ready).isInstanceOfAny(GovernanceException.class,
                    PublicationException.class);
        } finally {
            fixture.db.rollback();
            fixture.db.setAutoCommit(true);
        }
        ready();
    }

    @Test
    void untrustedVerifierIsRejectedBeforeExecutionAndMigrationRefusesIt() throws Exception {
        String definition = jdbc.queryForObject("SELECT pg_get_functiondef(?::regprocedure)", String.class,
                fixture.schema + ".korg_schema_problem(text)");
        jdbc.execute("CREATE OR REPLACE FUNCTION " + fixture.schema
                + ".korg_schema_problem(mode text) RETURNS text LANGUAGE plpgsql SET search_path=pg_catalog AS $$ BEGIN RAISE EXCEPTION 'UNTRUSTED_EXECUTED'; END $$");
        try {
            assertThatThrownBy(PostgresCatalogCompatibilityTest::ready).isInstanceOf(GovernanceException.class)
                    .hasMessageContaining("origin_schema_not_ready");
            assertThatThrownBy(() -> fixture.run("postgres-catalog-compat-expand.sql"))
                    .hasMessageContaining("PGCAT_UNTRUSTED_BASE").hasMessageNotContaining("UNTRUSTED_EXECUTED");
        } finally {
            jdbc.execute(definition);
        }
        ready();
    }

    @Test
    void failedMigrationRollsBackBothFunctionReplacements() throws Exception {
        fixture.run("postgres-catalog-compat-rollback.sql");
        Map<String, String> before = bodies();
        assertThat(before).isEqualTo(legacy);
        String rows = fixture.records();
        jdbc.execute("ALTER TABLE " + fixture.schema + ".knowledge_source DISABLE ROW LEVEL SECURITY");
        try {
            assertThatThrownBy(() -> fixture.run("postgres-catalog-compat-expand.sql"))
                    .hasMessageContaining("PGCAT_POSTCHECK_FAILED");
            assertThat(bodies()).isEqualTo(before);
            assertThat(fixture.records()).isEqualTo(rows);
        } finally {
            jdbc.execute("ALTER TABLE " + fixture.schema + ".knowledge_source ENABLE ROW LEVEL SECURITY");
        }
        fixture.run("postgres-catalog-compat-expand.sql");
        ready();
    }
    @Test
    void nonSuperuserSchemaOwnerCanMigrateAndPassAllActiveChecks(TestInfo info) throws Exception {
        var other = new GovernanceMigrationTest();
        String role = "pgcat_owner_" + UUID.randomUUID().toString().replace("-", "");
        other.fixture(info);
        try {
            other.migrate();
            for (String file : List.of("knowledge-gov002.sql", "knowledge-publication-foundation.sql",
                    "knowledge-publication-worker.sql", "knowledge-origin-expand.sql",
                    "knowledge-origin-verifiers.sql")) {
                other.run(file);
            }
            var scoped = new JdbcTemplate(new SingleConnectionDataSource(other.db, true));
            scoped.execute(
                    "CREATE ROLE " + role + " NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS");
            scoped.execute("GRANT " + role + " TO CURRENT_USER WITH INHERIT TRUE, SET TRUE");
            scoped.execute("ALTER SCHEMA " + other.schema + " OWNER TO " + role);
            var relations = scoped.queryForList(
                    "SELECT format('%I.%I',n.nspname,c.relname) name FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=? AND c.relkind='r'",
                    String.class, other.schema);
            for (String table : relations) {
                scoped.execute("ALTER TABLE " + table + " OWNER TO " + role);
            }
            var functions = scoped.queryForList(
                    "SELECT format('%I.%I(%s)',n.nspname,p.proname,pg_get_function_identity_arguments(p.oid)) name FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname=?",
                    String.class, other.schema);
            for (String function : functions) {
                scoped.execute("ALTER FUNCTION " + function + " OWNER TO " + role);
            }
            scoped.execute("SET ROLE " + role);
            assertThat(scoped.queryForObject("SELECT rolsuper OR rolbypassrls FROM pg_roles WHERE rolname=current_user",
                    Boolean.class)).isFalse();
            other.run("postgres-catalog-compat-expand.sql");
            OriginSchema.require(scoped, other.schema);
            new GovernanceSchemaCheck(scoped, other.schema).requireReady();
            new GovernanceWorkflowSchema(scoped, other.schema).requireReady();
            new PublicationSchema(scoped, other.schema, false).requireWorkerReady();
            other.run("postgres-catalog-compat-rollback.sql");
            new GovernanceSchemaCheck(scoped, other.schema).requireReady();
        } finally {
            other.sql("ROLLBACK");
            other.sql("RESET ROLE");
            other.cleanup();
            jdbc.execute("DROP ROLE IF EXISTS " + role);
        }
    }

    @Test
    void migrationAcceptsCrLfOperatorFilesAndKeepsTrustedNormalizedBodies() throws Exception {
        String crlf = script("postgres-catalog-compat-expand.sql").replace("\n", "\r\n");
        assertThat(crlf).doesNotContain("\r\r\n");
        jdbc.execute(crlf);
        ready();
        fixture.run("postgres-catalog-compat-rollback.sql");
        assertThat(bodies()).isEqualTo(legacy);
        fixture.run("postgres-catalog-compat-expand.sql");
        ready();
    }

}
