package ctu.project.DuriCare.knowledge.governance;

import ctu.project.DuriCare.testing.IsolatedDatabaseTest;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import static org.assertj.core.api.Assertions.*;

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
        fixture.sql("CREATE TABLE " + fixture.schema + ".agent_message(id bigint primary key,content text); CREATE TABLE " + fixture.schema + ".alert(id bigint primary key,message varchar(1000))");
        fixture.sql("INSERT INTO " + fixture.schema + ".agent_message VALUES(11,'TEST historical'); INSERT INTO " + fixture.schema + ".alert VALUES(22,'TEST historical alert')");
    }

    @AfterEach
    void cleanup() throws Exception {
        if (fixture != null) fixture.cleanup();
    }

    GovernedEvidenceSchema readiness() {
        return new GovernedEvidenceSchema(new JdbcTemplate(new SingleConnectionDataSource(fixture.db, true)), fixture.schema);
    }

    @Test
    void nullableExpansionPreservesHistoryAndOldWriterRepeatAndReadiness() throws Exception {
        assertThatThrownBy(() -> readiness().requireReady()).isInstanceOf(IllegalStateException.class);
        fixture.run("governed-evidence-expand.sql");
        readiness().requireReady();
        fixture.run("governed-evidence-expand.sql");
        assertThat(fixture.text("SELECT content||':'||(knowledge_evidence IS NULL)::text FROM " + fixture.schema + ".agent_message WHERE id=11")).isEqualTo("TEST historical:true");
        assertThat(fixture.text("SELECT message||':'||(knowledge_evidence IS NULL)::text FROM " + fixture.schema + ".alert WHERE id=22")).isEqualTo("TEST historical alert:true");
        fixture.sql("INSERT INTO " + fixture.schema + ".agent_message(id,content) VALUES(12,'TEST old writer'); UPDATE " + fixture.schema + ".alert SET message='TEST old image update' WHERE id=22");
        assertThat(fixture.number("SELECT count(*) FROM " + fixture.schema + ".agent_message WHERE knowledge_evidence IS NULL")).isEqualTo(2);
    }

    @Test
    void columnDriftFailsAtomicallyWithoutAddingOtherColumn() throws Exception {
        fixture.sql("ALTER TABLE " + fixture.schema + ".agent_message ADD COLUMN knowledge_evidence text");
        assertThatThrownBy(() -> fixture.run("governed-evidence-expand.sql")).isInstanceOf(java.sql.SQLException.class);
        assertThat(fixture.number("SELECT count(*) FROM information_schema.columns WHERE table_schema='" + fixture.schema + "' AND table_name='alert' AND column_name='knowledge_evidence'")).isZero();
        assertThatThrownBy(() -> readiness().requireReady()).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void browserPrivilegeAndWorkerDriftFailExpansionWithoutChangingHistoricalRows() throws Exception {
        fixture.sql("GRANT SELECT ON " + fixture.schema + ".alert TO anon");
        assertThatThrownBy(() -> fixture.run("governed-evidence-expand.sql")).isInstanceOf(java.sql.SQLException.class);
        assertThat(fixture.number("SELECT count(*) FROM information_schema.columns WHERE table_schema='" + fixture.schema + "' AND column_name='knowledge_evidence'")).isZero();
        fixture.sql("REVOKE SELECT ON " + fixture.schema + ".alert FROM anon; ALTER TABLE " + fixture.schema + ".knowledge_publication DISABLE TRIGGER kp_guard");
        assertThatThrownBy(() -> fixture.run("governed-evidence-expand.sql")).isInstanceOf(java.sql.SQLException.class);
        assertThat(fixture.text("SELECT message FROM " + fixture.schema + ".alert WHERE id=22")).isEqualTo("TEST historical alert");
    }
}
