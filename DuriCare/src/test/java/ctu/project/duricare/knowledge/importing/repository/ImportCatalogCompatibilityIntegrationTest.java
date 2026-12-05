package ctu.project.duricare.knowledge.importing.repository;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.service.ImportJson;
import ctu.project.duricare.testing.IsolatedDatabaseTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@IsolatedDatabaseTest
class ImportCatalogCompatibilityIntegrationTest {
    static final String SCHEMA = "test_gov002_c_" + UUID.randomUUID().toString().replace("-", "");
    @BeforeAll
    static void setup() throws Exception {
        ImportCatalogPgFixture.create(SCHEMA);
        ImportCatalog.requireReady(ImportCatalogPgFixture.data(), SCHEMA);
        try (var c = ImportCatalogPgFixture.data().getConnection()) {
            ImportCatalogPgFixture.reparse(c, SCHEMA);
        }
    }
    @Test
    void restoredCatalogIsAcceptedWithoutChangingRowsOrConnectionSettings() throws Exception {
        try (var c = ImportCatalogPgFixture.data().getConnection(); var s = c.createStatement()) {
            try (var r = s.executeQuery(
                    "SELECT NOT rolsuper AND NOT rolcreatedb AND NOT rolcreaterole AND NOT rolbypassrls FROM pg_roles WHERE rolname=current_user")) {
                r.next();
                assertTrue(r.getBoolean(1));
            }
            var before = ImportCatalogPgFixture.rows(c, SCHEMA);
            String actual = ImportCatalog.read(c, SCHEMA);
            var expected = ImportCatalogRepresentationsTest.expected();
            assertNotEquals(expected, ImportJson.JSON.readTree(actual));
            assertEquals(expected, ImportCatalogRepresentations.canonicalCatalog(ImportJson.JSON.readTree(actual)));
            s.execute("SET search_path=pg_catalog,public");
            ImportCatalog.requireReady(new SingleConnectionDataSource(c, true), SCHEMA);
            try (var r = s.executeQuery("SHOW search_path")) {
                r.next();
                assertEquals("pg_catalog, public", r.getString(1));
            }
            assertTrue(c.getAutoCommit());
            assertEquals(before, ImportCatalogPgFixture.rows(c, SCHEMA));
        }
    }
    @ParameterizedTest
    @ValueSource(strings = {"textLength", "textBytes", "parser", "state", "receipt", "preview", "expiry", "notValid",
            "noInherit", "missing", "extra", "notNull", "type", "acl", "rls", "policy", "trigger", "body",
            "securityDefiner", "index"})
    void actualDatabaseDriftStillReturns503(String fault) throws Exception {
        try (var c = ImportCatalogPgFixture.data().getConnection(); var s = c.createStatement()) {
            c.setAutoCommit(false);
            var before = ImportCatalogPgFixture.rows(c, SCHEMA);
            try {
                String table = "knowledge_import_session", name = "ki_session_shape", replacement = null;
                for (var alias : ImportCatalogRepresentationsTest.aliases()) {
                    String candidate = alias.path("constraint").asString();
                    if ((fault.startsWith("text") && candidate.endsWith("extracted_text_check"))
                            || (fault.equals("parser") && candidate.endsWith("parser_check"))
                            || (fault.equals("state") && candidate.endsWith("state_check"))) {
                        table = alias.path("table").asString();
                        name = candidate;
                    }
                }
                if (Set.of("textLength", "textBytes", "parser", "state", "receipt", "preview", "expiry", "notValid",
                        "noInherit").contains(fault)) {
                    try (var r = s
                            .executeQuery("SELECT pg_get_constraintdef(oid,false) FROM pg_constraint WHERE conrelid='"
                                    + SCHEMA + "." + table + "'::regclass AND conname='" + name + "'")) {
                        assertTrue(r.next());
                        replacement = r.getString(1);
                    }
                    replacement = switch (fault) {
                        case "textLength" -> replacement.replace("120000", "120001");
                        case "textBytes" -> replacement.replace("480000", "480001");
                        case "parser" -> replacement.replace("PDFBox", "EVIL");
                        case "state" -> replacement.replace("EXPIRED", "OTHER");
                        case "receipt" -> replacement.replace("(receipt IS NOT NULL)", "true");
                        case "preview" -> replacement.replace("2097152", "2097153");
                        case "expiry" ->
                            replacement.replace("(transitioned_at + '30 days'", "(transitioned_at + '31 days'");
                        case "notValid" -> replacement + " NOT VALID";
                        case "noInherit" -> replacement + " NO INHERIT";
                        default -> throw new AssertionError(fault);
                    };
                    s.execute("ALTER TABLE " + SCHEMA + "." + table + " DROP CONSTRAINT " + name);
                    s.execute("ALTER TABLE " + SCHEMA + "." + table + " ADD CONSTRAINT " + name + " " + replacement);
                } else {
                    String ddl = switch (fault) {
                        case "missing" -> "ALTER TABLE %s.knowledge_import_session DROP CONSTRAINT ki_session_shape";
                        case "extra" ->
                            "ALTER TABLE %s.knowledge_import_document ADD CONSTRAINT unexpected CHECK(length(parser_version)>0)";
                        case "notNull" ->
                            "ALTER TABLE %s.knowledge_import_document ALTER COLUMN parser_version DROP NOT NULL";
                        case "type" ->
                            "ALTER TABLE %s.knowledge_import_document ALTER COLUMN parser_version TYPE varchar(81)";
                        case "acl" -> "GRANT SELECT ON %s.knowledge_import_document TO PUBLIC";
                        case "rls" -> "ALTER TABLE %s.knowledge_import_document DISABLE ROW LEVEL SECURITY";
                        case "policy" -> "CREATE POLICY unexpected ON %s.knowledge_import_document USING(true)";
                        case "trigger" ->
                            "ALTER TABLE %s.knowledge_import_document DISABLE TRIGGER ki_document_immutable";
                        case "body" ->
                            "CREATE OR REPLACE FUNCTION %s.ki_append_only() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $bad$ BEGIN RETURN NEW; END $bad$";
                        case "securityDefiner" -> "ALTER FUNCTION %s.ki_append_only() SECURITY DEFINER";
                        case "index" -> "DROP INDEX %s.ki_session_owner_page";
                        default -> throw new AssertionError(fault);
                    };
                    s.execute(ddl.formatted(SCHEMA));
                }
                var failure = assertThrows(ImportFailure.class,
                        () -> ImportCatalog.requireReady(new SingleConnectionDataSource(c, true), SCHEMA), fault);
                assertEquals(503, failure.status());
                assertEquals("import_schema_not_ready", failure.code());
                assertEquals(before, ImportCatalogPgFixture.rows(c, SCHEMA));
            } finally {
                c.rollback();
                c.setAutoCommit(true);
            }
            ImportCatalog.requireReady(ImportCatalogPgFixture.data(), SCHEMA);
        }
    }
}
