package ctu.project.duricare.knowledge.governance;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.postgresql.util.PSQLException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import ctu.project.duricare.knowledge.publication.exception.PublicationException;
import ctu.project.duricare.knowledge.publication.repository.PublicationSchema;
import ctu.project.duricare.knowledge.publication.service.PublicationCanonical;
import ctu.project.duricare.knowledge.publication.service.PublicationCodecTestAccess;
import ctu.project.duricare.testing.IsolatedDatabaseTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@IsolatedDatabaseTest
class PublicationMigrationTest {
    GovernanceMigrationTest fixture;
    PublicationSchema readiness;

    @BeforeEach
    void setup(TestInfo info) throws Exception {
        fixture = new GovernanceMigrationTest();
        fixture.fixture(info);
        fixture.migrate();
        fixture.run("knowledge-gov002.sql");
        readiness = new PublicationSchema(new JdbcTemplate(new SingleConnectionDataSource(fixture.db, true)),
                fixture.schema, false);
    }

    @AfterEach
    void cleanup() throws Exception {
        if (fixture != null) {
            fixture.cleanup();
        }
    }

    void migrate() throws Exception {
        try {
            if (Boolean.getBoolean("publication.capture-catalog")) {
                try {
                    fixture.sql(Files.readString(Path.of("target/publication/bootstrap-foundation.sql"))
                            .replace("__SCHEMA__", fixture.schema));
                } catch (SQLException failure) {
                    fixture.sql("ROLLBACK");
                    throw failure;
                }
            } else {
                fixture.run("knowledge-publication-foundation.sql");
            }
        } catch (PSQLException failure) {
            var detail = failure.getServerErrorMessage();
            if (detail != null) {
                System.out.println("TEST SQL diagnostic: " + detail.getWhere() + " / " + detail.getInternalQuery()
                        + " / position=" + detail.getInternalPosition());
            }
            throw failure;
        }
    }

    String releaseScript(boolean expectedCrlf) throws Exception {
        String sql = new String(
                getClass().getResourceAsStream("/db/knowledge-publication-foundation.sql").readAllBytes(),
                StandardCharsets.UTF_8).replace("\r\n", "\n").replace("__SCHEMA__", fixture.schema);
        if (!expectedCrlf) {
            return sql;
        }
        var pattern = Pattern.compile("(\\$prerequisite_body\\$)(.*?)(\\$prerequisite_body\\$)", Pattern.DOTALL);
        var matcher = pattern.matcher(sql);
        var out = new StringBuffer();
        int matches = 0;
        while (matcher.find()) {
            matcher.appendReplacement(out, Matcher
                    .quoteReplacement(matcher.group(1) + matcher.group(2).replace("\n", "\r\n") + matcher.group(3)));
            matches++;
        }
        matcher.appendTail(out);
        assertThat(matches).isEqualTo(2);
        return out.toString();
    }

    void verifierBody(String name, boolean crlf, boolean tampered) throws Exception {
        String signature = fixture.schema + "." + name + (name.equals("kg_schema_problem") ? "(text)" : "()");
        String body = fixture.text("SELECT prosrc FROM pg_proc WHERE oid='" + signature + "'::regprocedure");
        String definition = fixture.text("SELECT pg_get_functiondef('" + signature + "'::regprocedure)");
        String replacement = body.replace("\r\n", "\n");
        if (crlf) {
            replacement = replacement.replace("\n", "\r\n");
        }
        if (tampered) {
            replacement += "\n-- TEST changed verifier body";
        }
        fixture.sql(definition.replace(body, replacement));
    }

    void executeRelease(String sql) throws Exception {
        try {
            fixture.sql(sql);
        } catch (SQLException failure) {
            fixture.sql("ROLLBACK");
            throw failure;
        }
    }

    @ParameterizedTest
    @CsvSource({"false,false", "true,false", "false,true", "true,true"})
    void prerequisiteAuthenticationNormalizesStoredAndExpectedNewlines(boolean storedCrlf, boolean expectedCrlf)
            throws Exception {
        fixture.seed();
        verifierBody("kg_schema_problem", storedCrlf, false);
        verifierBody("kg2_schema_problem", storedCrlf, false);
        String rows = fixture.records();
        String script = releaseScript(expectedCrlf);
        executeRelease(script);
        readiness.requireReady();
        String catalog = fixture.catalog();
        executeRelease(script);
        readiness.requireReady();
        assertThat(fixture.records()).isEqualTo(rows);
        assertThat(fixture.catalog()).isEqualTo(catalog);
    }

    @Test
    void repeatAuthenticatesCrlfPublicationVerifierWithoutWeakeningCatalog() throws Exception {
        migrate();
        String rows = fixture.records();
        String catalog = fixture.catalog();
        verifierBody("kp_schema_problem", true, false);
        readiness.requireReady();
        migrate();
        readiness.requireReady();
        assertThat(fixture.records()).isEqualTo(rows);
        assertThat(fixture.catalog()).isEqualTo(catalog);
    }

    @Test
    void newlineNormalizationStillRejectsAlteredGovernanceBodyWithoutPartialDdl() throws Exception {
        verifierBody("kg_schema_problem", true, true);
        String catalog = fixture.catalog();
        String rows = fixture.records();
        assertThatThrownBy(() -> executeRelease(releaseScript(true))).isInstanceOf(SQLException.class)
                .hasMessageContaining("Untrusted governance prerequisite");
        assertThat(fixture.catalog()).isEqualTo(catalog);
        assertThat(fixture.records()).isEqualTo(rows);
    }

    @Test
    @EnabledIfSystemProperty(named = "publication.capture-catalog", matches = "true")
    void capturePristineDisposableCatalogOnlyWhenExplicitlyRequested() throws Exception {
        migrate();
        String query = Files.readString(Path.of("docs/knowledge-publication/catalog-query.sql.txt"))
                .replace("__SCHEMA__", fixture.schema);
        String json = fixture.text(query).replace(fixture.schema, "__SCHEMA__");
        Path output = Path.of("target/publication/pristine-catalog.json");
        Files.createDirectories(output.getParent());
        Files.writeString(output, json);
        assertThat(json).contains("kp_guard", "kp_coherent", "columns", "constraints");
    }

    @Test
    void expansionRepeatPreservesExistingRowsAndExactCatalog() throws Exception {
        fixture.seed();
        String before = fixture.records();
        migrate();
        readiness.requireReady();
        String catalog = fixture.catalog();
        migrate();
        readiness.requireReady();
        assertThat(fixture.records()).isEqualTo(before);
        assertThat(fixture.catalog()).isEqualTo(catalog);
        assertThat(fixture.number(
                "SELECT count(*) FROM pg_roles WHERE rolname=current_user AND NOT rolsuper AND NOT rolbypassrls"))
                .isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"column", "extra_column", "check", "index", "trigger_disabled", "trigger_when",
            "guard_body", "verifier_body", "policy", "rls", "direct_grant", "parent_grant", "function_parent"})
    void driftFailsReadinessAndRepeatWithoutRepair(String fault) throws Exception {
        migrate();
        String s = fixture.schema;
        switch (fault) {
            case "column" ->
                fixture.sql("ALTER TABLE " + s + ".knowledge_publication ALTER COLUMN manifest DROP NOT NULL");
            case "extra_column" ->
                fixture.sql("ALTER TABLE " + s + ".knowledge_publication ADD COLUMN unexpected text");
            case "check" -> fixture.sql("ALTER TABLE " + s
                    + ".knowledge_publication_job DROP CONSTRAINT knowledge_publication_job_max_claims_check");
            case "index" -> {
                fixture.sql("DROP INDEX " + s + ".kp_one_pending");
                fixture.sql(
                        "CREATE UNIQUE INDEX kp_one_pending ON " + s + ".knowledge_publication(source_id) WHERE false");
            }
            case "trigger_disabled" ->
                fixture.sql("ALTER TABLE " + s + ".knowledge_publication DISABLE TRIGGER kp_guard");
            case "trigger_when" -> {
                fixture.sql("DROP TRIGGER kp_guard ON " + s + ".knowledge_publication");
                fixture.sql("CREATE TRIGGER kp_guard BEFORE INSERT OR UPDATE OR DELETE ON " + s
                        + ".knowledge_publication FOR EACH ROW WHEN(false) EXECUTE FUNCTION " + s + ".kp_guard()");
            }
            case "guard_body" -> fixture.sql("CREATE OR REPLACE FUNCTION " + s
                    + ".kp_guard() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $$ BEGIN RETURN NEW; END $$");
            case "verifier_body" -> fixture.sql("CREATE OR REPLACE FUNCTION " + s
                    + ".kp_schema_problem() RETURNS text LANGUAGE plpgsql SET search_path=pg_catalog AS $$ BEGIN RETURN NULL; END $$");
            case "policy" ->
                fixture.sql("CREATE POLICY unexpected ON " + s + ".knowledge_publication FOR SELECT USING(true)");
            case "rls" -> fixture.sql("ALTER TABLE " + s + ".knowledge_publication DISABLE ROW LEVEL SECURITY");
            case "direct_grant" -> fixture.sql("GRANT SELECT ON " + s + ".knowledge_publication TO anon");
            case "parent_grant" -> {
                fixture.parentRole();
                fixture.sql("GRANT SELECT ON " + s + ".knowledge_publication TO " + fixture.parent);
            }
            case "function_parent" -> {
                fixture.parentRole();
                fixture.sql("GRANT EXECUTE ON FUNCTION " + s + ".kp_canonical(jsonb) TO " + fixture.parent);
            }
        }
        String before = fixture.catalog();
        assertThatThrownBy(readiness::requireReady).isInstanceOf(PublicationException.class);
        assertThatThrownBy(this::migrate).isInstanceOf(SQLException.class);
        assertThat(fixture.catalog()).isEqualTo(before);
    }

    @Test
    void partialSchemaFailsWithoutSilentlyCompletingIt() throws Exception {
        fixture.sql("CREATE TABLE " + fixture.schema + ".knowledge_publication_head(source_id uuid)");
        String before = fixture.catalog();
        assertThatThrownBy(this::migrate).isInstanceOf(SQLException.class);
        assertThat(fixture.catalog()).isEqualTo(before);
    }

    @Test
    void missingExpansionFailsReadinessWithoutDDL() throws Exception {
        String before = fixture.catalog();
        assertThatThrownBy(readiness::requireReady).isInstanceOf(PublicationException.class);
        assertThat(fixture.catalog()).isEqualTo(before);
    }

    @Test
    void javaAndPgCanonicalUnicodeGoldenMatch() throws Exception {
        migrate();
        var chunk = PublicationCanonical.object("chunkId", UUID.fromString("10000000-0000-0000-0000-000000000001"),
                "position", 0, "chunkTitle", "TEST", "topic", "GENERAL", "stage", null, "content",
                "Sầu riêng e\u0301 — \"TEST\"\\\n\t", "locator", "TEST §1");
        var jdbc = new JdbcTemplate(new SingleConnectionDataSource(fixture.db, true));
        assertThat(jdbc.queryForObject("SELECT " + fixture.schema + ".kp_canonical(?::jsonb)", String.class,
                PublicationCodecTestAccess.JSON.writeValueAsString(chunk)))
                .isEqualTo(PublicationCanonical.encode(chunk));
    }
}
