package ctu.project.DuriCare.knowledge.governance;

import ctu.project.DuriCare.testing.IsolatedDatabaseTest;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.nio.file.*;

import static org.assertj.core.api.Assertions.*;

@IsolatedDatabaseTest
class PublicationWorkerMigrationTest {
    GovernanceMigrationTest fixture;
    PublicationSchema readiness;

    @BeforeEach
    void setup(TestInfo info) throws Exception {
        fixture = new GovernanceMigrationTest();
        fixture.fixture(info);
        fixture.migrate();
        fixture.run("knowledge-gov002.sql");
        fixture.run("knowledge-publication-foundation.sql");
        readiness = new PublicationSchema(new JdbcTemplate(new SingleConnectionDataSource(fixture.db, true)), fixture.schema, false);
    }

    @AfterEach
    void cleanup() throws Exception {
        if (fixture != null) fixture.cleanup();
    }

    @Test
    void workerBridgePreservesFoundationRowsRepeatAndExactCatalog() throws Exception {
        fixture.seed();
        String before = fixture.records();
        readiness.requireReady();
        assertThatThrownBy(readiness::requireWorkerReady).isInstanceOf(PublicationException.class);
        fixture.run("knowledge-publication-worker.sql");
        readiness.requireReady();
        readiness.requireWorkerReady();
        String catalog = fixture.catalog();
        fixture.run("knowledge-publication-worker.sql");
        assertThat(fixture.records()).isEqualTo(before);
        assertThat(fixture.catalog()).isEqualTo(catalog);
        String query = Files.readString(Path.of("docs/knowledge-publication-worker/worker-catalog-query.sql.txt")).replace("__SCHEMA__", fixture.schema);
        String actual = fixture.text(query).replace(fixture.schema, "__SCHEMA__");
        var json = PublicationCanonical.JSON;
        assertThat(json.readTree(actual)).isEqualTo(json.readTree(Files.readString(Path.of("src/main/resources/db/knowledge-publication-worker-catalog.json"))));
        assertThat(fixture.number("SELECT count(*) FROM pg_roles WHERE rolname=current_user AND NOT rolsuper AND NOT rolbypassrls")).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"guard", "index", "trigger", "helper", "policy", "grant"})
    void workerDriftRejectsReadinessAndRepeatWithoutRepair(String fault) throws Exception {
        fixture.run("knowledge-publication-worker.sql");
        String s = fixture.schema;
        switch (fault) {
            case "guard" ->
                    fixture.sql("CREATE OR REPLACE FUNCTION " + s + ".kp_guard() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $$BEGIN RETURN NEW; END$$");
            case "index" -> fixture.sql("DROP INDEX " + s + ".kp_one_live_job");
            case "trigger" -> fixture.sql("ALTER TABLE " + s + ".knowledge_publication_run DISABLE TRIGGER kp_guard");
            case "helper" ->
                    fixture.sql("CREATE OR REPLACE FUNCTION " + s + ".kp_snapshot_valid(p_id uuid) RETURNS boolean LANGUAGE plpgsql SET search_path=pg_catalog AS $$BEGIN RETURN true; END$$");
            case "policy" ->
                    fixture.sql("CREATE POLICY unexpected ON " + s + ".knowledge_publication FOR SELECT USING(true)");
            case "grant" -> fixture.sql("GRANT EXECUTE ON FUNCTION " + s + ".kp_receipt_valid(uuid) TO anon");
        }
        String before = fixture.catalog();
        assertThatThrownBy(readiness::requireWorkerReady).isInstanceOf(PublicationException.class);
        assertThatThrownBy(() -> fixture.run("knowledge-publication-worker.sql")).isInstanceOf(java.sql.SQLException.class);
        assertThat(fixture.catalog()).isEqualTo(before);
    }

    @Test
    void javaAndPgPointIdsAndCanonicalReceiptMatch() throws Exception {
        fixture.run("knowledge-publication-worker.sql");
        var p = java.util.UUID.randomUUID();
        var r = java.util.UUID.randomUUID();
        var c = java.util.UUID.randomUUID();
        var id = java.util.UUID.nameUUIDFromBytes(("duricare:govpub:v1:" + p + ":" + r + ":" + c).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(fixture.text("SELECT " + fixture.schema + ".kp_point_id('" + p + "','" + r + "','" + c + "')")).isEqualTo(id.toString());
        var receipt = PublicationCanonical.object("kind", "INDEX", "publicationId", p, "jobId", java.util.UUID.randomUUID(), "runId", r, "fence", 1L, "manifestHash", "a".repeat(64), "fingerprintHash", "b".repeat(64), "points", java.util.List.of(PublicationCanonical.object("pointId", id, "chunkId", c, "chunkHash", "c".repeat(64), "contentHash", "d".repeat(64))));
        String encoded = PublicationCanonical.encode(receipt);
        assertThat(fixture.text("SELECT " + fixture.schema + ".kp_canonical($json$" + encoded + "$json$::jsonb)")).isEqualTo(encoded);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void generatedTransportHandlesLfCrlfVisibleSchemaAndExactRepeat(boolean crlf) throws Exception {
        fixture.seed();
        String before = fixture.records();
        fixture.sql("SET search_path TO " + fixture.schema + ",public");
        String callerPath = fixture.text("SELECT current_setting('search_path')");
        String sql = Files.readString(Path.of("src/main/resources/db/knowledge-publication-worker-apply.sql"))
                .replace("\r\n", "\n").replace("__SCHEMA__", fixture.schema);
        if (crlf) sql = sql.replace("\n", "\r\n");
        fixture.sql(sql);
        readiness.requireWorkerReady();
        String catalog = fixture.catalog();
        fixture.sql(sql);
        readiness.requireWorkerReady();
        assertThat(fixture.catalog()).isEqualTo(catalog);
        assertThat(fixture.records()).isEqualTo(before);
        assertThat(fixture.text("SELECT current_setting('search_path')")).isEqualTo(callerPath);
    }
}
