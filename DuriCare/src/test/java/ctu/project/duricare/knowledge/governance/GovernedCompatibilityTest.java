package ctu.project.duricare.knowledge.governance;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import ctu.project.duricare.knowledge.publication.exception.PublicationException;
import ctu.project.duricare.knowledge.publication.repository.PublicationSchema;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedEvidenceSchema;
import ctu.project.duricare.testing.IsolatedDatabaseTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@IsolatedDatabaseTest
class GovernedCompatibilityTest {
    GovernanceMigrationTest f;
    PublicationSchema ready;

    @BeforeEach
    void setup(TestInfo i) throws Exception {
        f = new GovernanceMigrationTest();
        f.fixture(i);
        f.migrate();
        f.run("knowledge-gov002.sql");
        f.run("knowledge-publication-foundation.sql");
        f.run("knowledge-publication-worker.sql");
        ready = new PublicationSchema(new JdbcTemplate(new SingleConnectionDataSource(f.db, true)), f.schema, false);
    }

    @AfterEach
    void cleanup() throws Exception {
        if (f != null) {
            f.cleanup();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"LF", "CRLF"})
    void authenticateAndVerifyEquivalentBodiesWithoutChangingDatabase(String newline) throws Exception {
        if (newline.equals("CRLF")) {
            for (String name : new String[]{"kp_canonical(jsonb)", "kp_guard()", "kp_coherent()",
                    "kp_snapshot_valid(uuid)", "kp_point_id(uuid,uuid,uuid)", "kp_receipt_valid(uuid)",
                    "kp_schema_problem()"}) {
                String definition = f.text("SELECT pg_get_functiondef('" + f.schema + "." + name + "'::regprocedure)");
                f.sql(definition.replace("\r\n", "\n").replace("\n", "\r\n"));
            }
        }
        String catalog = f.catalog(), rows = f.records();
        ready.requireReady();
        ready.requireWorkerReady();
        assertThat(f.catalog()).isEqualTo(catalog);
        assertThat(f.records()).isEqualTo(rows);
        // Every non-newline change still invalidates the authenticated verifier.
        f.sql("CREATE OR REPLACE FUNCTION " + f.schema
                + ".kp_schema_problem() RETURNS text LANGUAGE plpgsql SET search_path=pg_catalog AS $$BEGIN RETURN null; END$$");
        assertThatThrownBy(ready::requireWorkerReady).isInstanceOf(PublicationException.class);
    }

    @Test
    void evidenceReadinessRejectsBrowserTablePrivilegeWithoutRepairingIt() throws Exception {
        f.sql("CREATE TABLE " + f.schema + ".agent_message(id bigint,knowledge_evidence jsonb); CREATE TABLE "
                + f.schema + ".alert(id bigint,knowledge_evidence jsonb)");
        var evidence = new GovernedEvidenceSchema(new JdbcTemplate(new SingleConnectionDataSource(f.db, true)),
                f.schema);
        evidence.requireReady();
        f.sql("GRANT SELECT ON " + f.schema + ".alert TO anon");
        String before = f.catalog();
        assertThatThrownBy(evidence::requireReady).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("PRIVACY");
        assertThat(f.catalog()).isEqualTo(before);
    }
}
