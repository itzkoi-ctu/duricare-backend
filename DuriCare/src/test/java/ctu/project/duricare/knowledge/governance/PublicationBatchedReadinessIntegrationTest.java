package ctu.project.duricare.knowledge.governance;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import ctu.project.duricare.knowledge.governance.exception.GovernanceException;
import ctu.project.duricare.knowledge.publication.exception.PublicationException;
import ctu.project.duricare.knowledge.publication.repository.PublicationSchema;
import ctu.project.duricare.testing.IsolatedDatabaseTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Actual PostgreSQL catalogs; no providers and no readiness cache. */
@IsolatedDatabaseTest
class PublicationBatchedReadinessIntegrationTest {
    GovernanceMigrationTest fixture;
    JdbcTemplate jdbc;
    @BeforeEach
    void setup(TestInfo info) throws Exception {
        fixture = new GovernanceMigrationTest();
        fixture.fixture(info);
        fixture.migrate();
        fixture.run("knowledge-gov002.sql");
        fixture.run("knowledge-publication-foundation.sql");
        jdbc = new JdbcTemplate(new SingleConnectionDataSource(fixture.db, true));
    }
    @AfterEach
    void close() throws Exception {
        if (fixture != null) {
            fixture.cleanup();
        }
    }
    void workerAndOrigin() throws Exception {
        fixture.run("knowledge-publication-worker.sql");
        fixture.run("knowledge-origin-expand.sql");
        fixture.run("knowledge-origin-verifiers.sql");
    }
    @ParameterizedTest
    @CsvSource({"false,false", "true,false", "false,true", "true,true"})
    void exactFoundationWorkerAndOriginCatalogsNeedOnePayloadStatement(boolean worker, boolean origin)
            throws Exception {
        if (worker) {
            fixture.run("knowledge-publication-worker.sql");
        }
        if (origin) {
            fixture.run("knowledge-origin-expand.sql");
            fixture.run("knowledge-origin-verifiers.sql");
        }
        var counted = new PublicationSqlLatency(jdbc.getDataSource(), 0);
        var schema = new PublicationSchema(new JdbcTemplate(counted), fixture.schema, false);
        if (worker) {
            schema.requireWorkerReady();
        } else {
            schema.requireReady();
        }
        // One GUC statement + one combined read; transaction control is not counted.
        assertThat(counted.statements.get()).isEqualTo(2);
        assertThat(fixture.text("SELECT current_setting('search_path')")).isNotEqualTo("pg_catalog");
    }
    @ParameterizedTest
    @ValueSource(strings = {"guard", "tableAcl", "columnAcl", "functionAcl", "policy", "originAcl", "originGuard",
            "partialOrigin", "verifier"})
    void batchRetainsAllFailClosedCatalogAndPrivacyChecks(String drift) throws Exception {
        workerAndOrigin();
        var schema = new PublicationSchema(jdbc, fixture.schema, false);
        schema.requireWorkerReady();
        String s = fixture.schema + ".";
        switch (drift) {
            case "guard" -> fixture.sql("ALTER TABLE " + s + "knowledge_publication DISABLE TRIGGER kp_guard");
            case "tableAcl" -> fixture.sql("GRANT SELECT ON " + s + "knowledge_publication TO anon");
            case "columnAcl" ->
                fixture.sql("GRANT SELECT(manifest) ON " + s + "knowledge_publication TO authenticated");
            case "functionAcl" -> fixture.sql("GRANT EXECUTE ON FUNCTION " + s + "kp_receipt_valid(uuid) TO anon");
            case "policy" -> fixture.sql("CREATE POLICY TEST_forbidden ON " + s + "knowledge_publication USING(true)");
            case "originAcl" -> fixture.sql("GRANT SELECT ON " + s + "knowledge_publication_origin TO anon");
            case "originGuard" ->
                fixture.sql("ALTER TABLE " + s + "knowledge_revision_origin DISABLE TRIGGER korg_revision_guard");
            case "partialOrigin" ->
                fixture.sql("ALTER TABLE " + s + "knowledge_origin_legacy_publication RENAME TO TEST_partial_origin");
            case "verifier" -> fixture.sql("CREATE OR REPLACE FUNCTION " + s
                    + "kp_schema_problem() RETURNS text LANGUAGE plpgsql SET search_path=pg_catalog AS $$BEGIN RAISE EXCEPTION 'TEST verifier must never execute'; END$$");
            default -> throw new AssertionError(drift);
        }
        assertThatThrownBy(schema::requireWorkerReady)
                .isInstanceOfAny(PublicationException.class, GovernanceException.class)
                .hasMessageNotContaining("TEST verifier must never execute");
    }
    @Test
    void laterCallsRecheckPrivilegesRatherThanReusingAProof() throws Exception {
        workerAndOrigin();
        var schema = new PublicationSchema(jdbc, fixture.schema, false);
        schema.requireWorkerReady();
        fixture.sql("GRANT SELECT ON " + fixture.schema + ".knowledge_publication TO anon");
        assertThatThrownBy(schema::requireWorkerReady).isInstanceOf(PublicationException.class);
        fixture.sql("REVOKE SELECT ON " + fixture.schema + ".knowledge_publication FROM anon");
        schema.requireWorkerReady();
    }
    @Test
    void workerEntryCannotAcceptFoundationOnlyCatalog() {
        var schema = new PublicationSchema(jdbc, fixture.schema, false);
        schema.requireReady();
        assertThatThrownBy(schema::requireWorkerReady).isInstanceOf(PublicationException.class);
    }
}
