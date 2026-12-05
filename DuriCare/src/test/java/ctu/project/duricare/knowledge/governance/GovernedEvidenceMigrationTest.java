package ctu.project.duricare.knowledge.governance;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import ctu.project.duricare.knowledge.retrieval.repository.GovernedEvidenceSchema;
import ctu.project.duricare.testing.IsolatedDatabaseTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@IsolatedDatabaseTest
class GovernedEvidenceMigrationTest {
    GovernanceMigrationTest fixture;

    @BeforeEach
    void setup(TestInfo info) throws Exception {
        fixture = new GovernanceMigrationTest();
        fixture.fixture(info);
        fixture.migrate();
        fixture.run("knowledge-gov002.sql");
        fixture.run("knowledge-publication-foundation.sql");
        fixture.run("knowledge-publication-worker.sql");
        fixture.sql(
                "CREATE TABLE " + fixture.schema + ".agent_message(id bigint primary key,content text); CREATE TABLE "
                        + fixture.schema + ".alert(id bigint primary key,message varchar(1000))");
        fixture.sql("INSERT INTO " + fixture.schema + ".agent_message VALUES(11,'TEST historical'); INSERT INTO "
                + fixture.schema + ".alert VALUES(22,'TEST historical alert')");
    }

    @AfterEach
    void cleanup() throws Exception {
        if (fixture != null) {
            fixture.cleanup();
        }
    }

    GovernedEvidenceSchema readiness() {
        return new GovernedEvidenceSchema(new JdbcTemplate(new SingleConnectionDataSource(fixture.db, true)),
                fixture.schema);
    }

    @Test
    void nullableExpansionPreservesHistoryAndOldWriterRepeatAndReadiness() throws Exception {
        assertThatThrownBy(() -> readiness().requireReady()).isInstanceOf(IllegalStateException.class);
        fixture.run("governed-evidence-expand.sql");
        readiness().requireReady();
        fixture.run("governed-evidence-expand.sql");
        assertThat(fixture.text("SELECT content||':'||(knowledge_evidence IS NULL)::text FROM " + fixture.schema
                + ".agent_message WHERE id=11")).isEqualTo("TEST historical:true");
        assertThat(fixture.text("SELECT message||':'||(knowledge_evidence IS NULL)::text FROM " + fixture.schema
                + ".alert WHERE id=22")).isEqualTo("TEST historical alert:true");
        fixture.sql("INSERT INTO " + fixture.schema + ".agent_message(id,content) VALUES(12,'TEST old writer'); UPDATE "
                + fixture.schema + ".alert SET message='TEST old image update' WHERE id=22");
        assertThat(fixture
                .number("SELECT count(*) FROM " + fixture.schema + ".agent_message WHERE knowledge_evidence IS NULL"))
                .isEqualTo(2);
    }

    @Test
    void columnDriftFailsAtomicallyWithoutAddingOtherColumn() throws Exception {
        fixture.sql("ALTER TABLE " + fixture.schema + ".agent_message ADD COLUMN knowledge_evidence text");
        assertThatThrownBy(() -> fixture.run("governed-evidence-expand.sql")).isInstanceOf(SQLException.class);
        assertThat(fixture.number("SELECT count(*) FROM information_schema.columns WHERE table_schema='"
                + fixture.schema + "' AND table_name='alert' AND column_name='knowledge_evidence'")).isZero();
        assertThatThrownBy(() -> readiness().requireReady()).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void browserPrivilegeAndWorkerDriftFailExpansionWithoutChangingHistoricalRows() throws Exception {
        fixture.sql("GRANT SELECT ON " + fixture.schema + ".alert TO anon");
        assertThatThrownBy(() -> fixture.run("governed-evidence-expand.sql")).isInstanceOf(SQLException.class);
        assertThat(fixture.number("SELECT count(*) FROM information_schema.columns WHERE table_schema='"
                + fixture.schema + "' AND column_name='knowledge_evidence'")).isZero();
        fixture.sql("REVOKE SELECT ON " + fixture.schema + ".alert FROM anon; ALTER TABLE " + fixture.schema
                + ".knowledge_publication DISABLE TRIGGER kp_guard");
        assertThatThrownBy(() -> fixture.run("governed-evidence-expand.sql")).isInstanceOf(SQLException.class);
        assertThat(fixture.text("SELECT message FROM " + fixture.schema + ".alert WHERE id=22"))
                .isEqualTo("TEST historical alert");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void directAndTransportExpansionHandleVisibleSchemaAndCrlf(boolean transport) throws Exception {
        fixture.sql("SET search_path TO " + fixture.schema + ",public");
        String callerPath = fixture.text("SELECT current_setting('search_path')");
        String file = transport ? "governed-evidence-expand-apply.sql" : "governed-evidence-expand.sql";
        String sql = Files.readString(Path.of("src/main/resources/db/" + file)).replace("\r\n", "\n")
                .replace("__SCHEMA__", fixture.schema).replace("\n", "\r\n");
        fixture.sql(sql);
        fixture.sql(sql);
        readiness().requireReady();
        assertThat(fixture.text("SELECT current_setting('search_path')")).isEqualTo(callerPath);
        assertThat(fixture.text("SELECT content||':'||(knowledge_evidence IS NULL)::text FROM " + fixture.schema
                + ".agent_message WHERE id=11")).isEqualTo("TEST historical:true");
    }
}
