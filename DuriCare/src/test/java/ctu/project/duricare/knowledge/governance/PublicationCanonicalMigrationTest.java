package ctu.project.duricare.knowledge.governance;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import ctu.project.duricare.knowledge.publication.exception.PublicationException;
import ctu.project.duricare.knowledge.publication.repository.PublicationSchema;
import ctu.project.duricare.knowledge.publication.service.PublicationCanonical;
import ctu.project.duricare.testing.IsolatedDatabaseTest;

import static ctu.project.duricare.knowledge.publication.service.PublicationCanonical.object;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Exact migration/catalog and canonical-wire tests on guarded disposable PostgreSQL. */
@IsolatedDatabaseTest
class PublicationCanonicalMigrationTest {
    private GovernanceMigrationTest fixture;
    private PublicationSchema readiness;

    @BeforeEach
    void setup(TestInfo info) throws Exception {
        fixture = new GovernanceMigrationTest();
        fixture.fixture(info);
        fixture.migrate();
        fixture.run("knowledge-gov002.sql");
        fixture.run("knowledge-publication-foundation.sql");
        fixture.run("knowledge-publication-worker.sql");
        readiness = new PublicationSchema(new JdbcTemplate(new SingleConnectionDataSource(fixture.db, true)),
                fixture.schema, false);
    }

    @AfterEach
    void cleanup() throws Exception {
        if (fixture != null) {
            fixture.cleanup();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void exactApplyRepeatPostcheckRollbackPreservesRowsAndCallerPath(boolean crlf) throws Exception {
        fixture.seed();
        String rows = fixture.records();
        fixture.sql("SET search_path TO " + fixture.schema + ",public");
        String path = fixture.text("SELECT current_setting('search_path')");
        String catalog = fixture.catalog();
        readiness.requireWorkerReady();
        run("apply", crlf);
        readiness.requireWorkerReady();
        run("postcheck", crlf);
        run("apply", crlf);
        readiness.requireReady();
        assertThat(fixture.records()).isEqualTo(rows);
        run("rollback", crlf);
        readiness.requireWorkerReady();
        assertThat(fixture.catalog()).isEqualTo(catalog);
        run("rollback", crlf);
        assertThat(fixture.records()).isEqualTo(rows);
        assertThat(fixture.text("SELECT current_setting('search_path')")).isEqualTo(path);
    }

    @Test
    void javaAndBothPostgresVersionsHaveIdenticalFullCanonicalBytesAndHashes() throws Exception {
        var values = new ArrayList<Object>();
        values.add("");
        values.add("Tiếng Việt 🌱 𐍈 e\u0301 \u2028\u2029 \" \\ literal\\n");
        for (int i = 1; i < 32; i++) {
            values.add(Character.toString(i));
        }
        values.add(List.of(true, false, -123, 9007199254740991L));
        values.add(null);
        var source = UUID.randomUUID();
        var revision = UUID.randomUUID();
        var chunk = object("chunkId", UUID.randomUUID(), "position", 0, "chunkTitle", "Đất 🌱",
                "topic", "GENERAL", "stage", null, "content", "Cây sầu riêng\n\t\\\"", "locator", "trang 21");
        values.add(chunk);
        values.add(object("sourceId", source, "revisionId", revision, "revisionNumber", 1,
                "sourceTitle", "Sổ tay", "sourceUrl", "https://example.invalid/test", "year", 2026,
                "edition", null, "assessedTier", "A", "tierPolicyVersion", "DURI-1B-v1", "chunks", List.of(chunk)));
        values.add(object("sourceId", source, "revisionId", revision, "revisionNumber", 1,
                "approvedRevisionVersion", 4, "decisionId", UUID.randomUUID(), "assignmentId", UUID.randomUUID(),
                "reviewerUserId", 12L, "contributorUserId", 3L, "policyVersion", "DURI-1B-v1", "assessedTier", "A",
                "checkedSource", true, "checkedFaithfulness", true, "checkedApplicability", true,
                "conflictOfInterestDeclared", false));
        values.add(object("projectionVersion", "DURI-PUB-1", "embeddingModelId", "TEST",
                "embeddingModelRevision", "TEST", "dimension", 3, "distance", "COSINE", "collection", "TEST"));
        var point = object("pointId", UUID.randomUUID(), "chunkId", UUID.randomUUID(),
                "chunkHash", "a".repeat(64), "contentHash", "b".repeat(64));
        values.add(point);
        values.add(object("kind", "INDEX", "publicationId", UUID.randomUUID(), "jobId", UUID.randomUUID(),
                "runId", UUID.randomUUID(), "fence", 1L, "manifestHash", "c".repeat(64),
                "fingerprintHash", "d".repeat(64), "points", List.of(point)));
        values.add(object("kind", "CLEANUP", "publicationId", UUID.randomUUID(), "jobId", UUID.randomUUID(),
                "runId", UUID.randomUUID(), "fence", 2L, "targetIndexRunIds", List.of(UUID.randomUUID()), "absent", true));
        for (boolean optimized : List.of(false, true)) {
            if (optimized) {
                run("apply", false);
            }
            for (Object value : values) {
                String expected = PublicationCanonical.encode(value);
                assertThat(canonical(expected)).isEqualTo(expected);
                assertThat(PublicationCanonical.hash(canonical(expected))).isEqualTo(PublicationCanonical.hash(expected));
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"unknown\":1}", "{\"originalExcerpt\":\"PRIVATE\"}", "1.5",
            "{\"pointId\":\"x\",\"chunkId\":\"y\",\"chunkHash\":\"z\"}",
            "{\"pointId\":\"x\",\"chunkId\":\"y\",\"chunkHash\":\"z\",\"contentHash\":\"a\",\"extra\":1}"})
    void malformedAndPrivateObjectsRemainRejected(String input) throws Exception {
        assertThatThrownBy(() -> canonical(input)).isInstanceOf(SQLException.class);
        run("apply", false);
        assertThatThrownBy(() -> canonical(input)).isInstanceOf(SQLException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"canonical", "verifier", "grant", "trigger", "index", "policy"})
    void migrationAndReadinessRefuseDriftWithoutRepair(String fault) throws Exception {
        run("apply", false);
        String s = fixture.schema;
        switch (fault) {
            case "canonical" -> fixture.sql("CREATE OR REPLACE FUNCTION " + s + ".kp_canonical(value jsonb) RETURNS text LANGUAGE plpgsql SET search_path=pg_catalog AS $$BEGIN RETURN 'tampered'; END$$");
            case "verifier" -> fixture.sql("CREATE OR REPLACE FUNCTION " + s + ".kp_schema_problem() RETURNS text LANGUAGE plpgsql SET search_path=pg_catalog AS $$BEGIN RETURN NULL; END$$");
            case "grant" -> fixture.sql("GRANT EXECUTE ON FUNCTION " + s + ".kp_canonical(jsonb) TO anon");
            case "trigger" -> fixture.sql("ALTER TABLE " + s + ".knowledge_publication_run DISABLE TRIGGER kp_guard");
            case "index" -> fixture.sql("DROP INDEX " + s + ".kp_one_live_job");
            case "policy" -> fixture.sql("CREATE POLICY unexpected ON " + s + ".knowledge_publication FOR SELECT USING(true)");
        }
        String before = fixture.catalog();
        assertThatThrownBy(readiness::requireWorkerReady).isInstanceOf(PublicationException.class);
        assertThatThrownBy(() -> run("apply", false)).isInstanceOf(SQLException.class);
        fixture.sql("ROLLBACK");
        assertThatThrownBy(() -> run("rollback", false)).isInstanceOf(SQLException.class);
        fixture.sql("ROLLBACK");
        assertThat(fixture.catalog()).isEqualTo(before);
    }

    @Test
    void largeUtf8TextCompletesWithinExistingTransactionDeadlineWithExactHash() throws Exception {
        run("apply", false);
        String input = "TEST tiếng Việt 🌱\n\\\"".repeat(6000);
        String expected = PublicationCanonical.encode(input);
        fixture.sql("BEGIN;SET LOCAL statement_timeout='10s'");
        try {
            assertThat(canonical(expected).getBytes(StandardCharsets.UTF_8)).isEqualTo(expected.getBytes(StandardCharsets.UTF_8));
        } finally {
            fixture.sql("ROLLBACK");
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void originExpansionRetainsExactBindingsAcrossApplyAndRollback(boolean compatible) throws Exception {
        fixture.run("knowledge-origin-expand.sql");
        fixture.run("knowledge-origin-verifiers.sql");
        if (compatible) {
            fixture.run("postgres-catalog-compat-expand.sql");
        }
        String before = fixture.catalog();
        readiness.requireWorkerReady();
        run("apply", false);
        run("postcheck", false);
        readiness.requireWorkerReady();
        run("rollback", false);
        readiness.requireWorkerReady();
        assertThat(fixture.catalog()).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void mixedLegacyAndOptimizedPairsAreRejectedWithoutExecutingVerifier(boolean replaceCanonical) throws Exception {
        run("apply", false);
        String legacy = Files.readString(Path.of("src/main/resources/db/knowledge-publication-worker.sql"))
                .replace("\r\n", "\n").replace("__SCHEMA__", fixture.schema);
        String name = replaceCanonical ? "kp_canonical" : "kp_schema_problem";
        String delimiter = replaceCanonical ? "$worker_body$" : "$worker_catalog$";
        int start = legacy.indexOf("CREATE OR REPLACE FUNCTION " + fixture.schema + "." + name + "(");
        int bodyStart = legacy.indexOf(delimiter, start);
        int end = legacy.indexOf(delimiter + ";", bodyStart + delimiter.length()) + delimiter.length() + 1;
        fixture.sql(legacy.substring(start, end));
        assertThatThrownBy(readiness::requireWorkerReady).isInstanceOf(PublicationException.class);
        assertThatThrownBy(() -> run("apply", false)).isInstanceOf(SQLException.class);
        fixture.sql("ROLLBACK");
    }

    private String canonical(String input) throws SQLException {
        try (var statement = fixture.db.prepareStatement("SELECT " + fixture.schema + ".kp_canonical(?::jsonb)")) {
            statement.setString(1, input);
            try (var rows = statement.executeQuery()) {
                rows.next();
                return rows.getString(1);
            }
        }
    }

    private void run(String action, boolean crlf) throws Exception {
        String sql = Files.readString(Path.of("src/main/resources/db/knowledge-publication-canonical-" + action + ".sql"))
                .replace("\r\n", "\n").replace("__SCHEMA__", fixture.schema);
        fixture.sql(crlf ? sql.replace("\n", "\r\n") : sql);
    }
}
