package ctu.project.duricare.knowledge.governance;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.repository.ImportCatalog;
import ctu.project.duricare.knowledge.importing.service.ImportJson;
import ctu.project.duricare.testing.TestDatabaseGuard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(TestDatabaseGuard.class)
class ImportMigrationIntegrationTest {
    static final String S = "test_gov002_c_" + UUID.randomUUID().toString().replace("-", "");
    static DriverManagerDataSource data;
    static String sql(String file) {
        return ImportCatalog.resource(file).replace("__SCHEMA__", S);
    }
    @BeforeAll
    static void fixture() throws Exception {
        GovernanceHttpFixture.createModel(S);
        data = new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"),
                System.getenv("IOTLAB_TEST_DB_USERNAME"), System.getenv("IOTLAB_TEST_DB_PASSWORD"));
    }
    static Map<String, String> oldHashes(Connection c) throws Exception {
        var result = new TreeMap<String, String>();
        try (var s = c.createStatement();
                var r = s.executeQuery("SELECT tablename FROM pg_tables WHERE schemaname='" + S
                        + "' AND tablename NOT LIKE 'knowledge_import_%' ORDER BY tablename")) {
            while (r.next()) {
                String t = r.getString(1);
                try (var inner = c.createStatement();
                        var rows = inner.executeQuery(
                                "SELECT md5(coalesce(string_agg(row_to_json(t)::text,E'\\n' ORDER BY row_to_json(t)::text COLLATE \"C\"),'')) FROM "
                                        + S + "." + t + " t")) {
                    rows.next();
                    result.put(t, rows.getString(1));
                }
            }
        }
        return result;
    }
    static Map<String, String> oldBodies(Connection c) throws Exception {
        var result = new TreeMap<String, String>();
        try (var s = c.createStatement();
                var r = s.executeQuery(
                        "SELECT p.proname,md5(p.prosrc) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='"
                                + S + "' AND p.proname NOT LIKE 'ki_%' ORDER BY p.proname")) {
            while (r.next()) {
                result.put(r.getString(1), r.getString(2));
            }
        }
        return result;
    }
    @Test
    void exactExpansionPreservesHistoricalRowsCatalogAndOldWriterThenDetectsDrift() throws Exception {
        try (var c = data.getConnection(); var s = c.createStatement()) {
            UUID source = UUID.randomUUID(), revision = UUID.randomUUID();
            c.setAutoCommit(false);
            s.execute("INSERT INTO " + S
                    + ".app_user(id,email,password_hash,role,created_at,enabled) VALUES(7001,'test-migration@example.invalid','TEST-only','ADMIN',clock_timestamp(),true)");
            s.execute("INSERT INTO " + S + ".knowledge_source(id,owner_user_id,created_at,updated_at,version) VALUES('"
                    + source + "',7001,clock_timestamp(),clock_timestamp(),0)");
            s.execute("INSERT INTO " + S
                    + ".knowledge_source_revision(id,source_id,revision_number,status,version,metadata,created_at,updated_at,draft_save_sequence) VALUES('"
                    + revision + "','" + source
                    + "',1,'DRAFT',0,'{\"title\":\"TEST preserved Vietnamese – 2 giờ\",\"sourceType\":\"OTHER\",\"proposedTier\":\"UNKNOWN\"}',clock_timestamp(),clock_timestamp(),0)");
            s.execute("UPDATE " + S + ".knowledge_source SET latest_revision_id='" + revision + "' WHERE id='" + source
                    + "'");
            s.execute("INSERT INTO " + S
                    + ".knowledge_chunk_revision(id,revision_id,chunk_id,position,title,topic,content,original_excerpt,locator) VALUES('"
                    + UUID.randomUUID() + "','" + revision + "','" + UUID.randomUUID()
                    + "',0,'TEST','GENERAL','TEST <30% – 2 giờ','TEST excerpt','TEST locator')");
            s.execute("INSERT INTO " + S
                    + ".knowledge_audit_event(id,source_id,revision_id,actor_user_id,occurred_at,action,new_status,new_version,metadata) VALUES('"
                    + UUID.randomUUID() + "','" + source + "','" + revision
                    + "',7001,clock_timestamp(),'SOURCE_CREATED','DRAFT',0,'{\"groups\":[\"metadata\",\"chunks\"]}')");
            c.commit();
            c.setAutoCommit(true);
            var rows = oldHashes(c);
            var bodies = oldBodies(c);
            s.execute(sql("knowledge-import-precheck.sql"));
            assertThrows(ImportFailure.class, () -> ImportCatalog.requireReady(data, S));
            s.execute(sql("knowledge-import-expand.sql"));
            assertEquals(rows, oldHashes(c));
            assertEquals(bodies, oldBodies(c));
            ImportCatalog.requireReady(data, S);
            s.execute(sql("knowledge-import-postcheck.sql"));
            assertTrue(s.executeQuery(
                    "SELECT " + S + ".kg_schema_problem('ready') IS NULL AND " + S + ".kg2_schema_problem() IS NULL")
                    .next());
            for (String mutation : List.of("DROP INDEX " + S + ".ki_session_owner_page",
                    "ALTER TABLE " + S + ".knowledge_import_session DROP CONSTRAINT ki_session_shape",
                    "ALTER TABLE " + S + ".knowledge_import_session DROP CONSTRAINT ki_session_document",
                    "ALTER TABLE " + S + ".knowledge_import_document DISABLE TRIGGER ki_document_immutable",
                    "ALTER TABLE " + S + ".knowledge_import_revision_snapshot DISABLE ROW LEVEL SECURITY",
                    "GRANT SELECT ON " + S + ".knowledge_import_document TO PUBLIC",
                    "ALTER FUNCTION " + S + ".ki_append_only() SECURITY DEFINER", "CREATE OR REPLACE FUNCTION " + S
                            + ".ki_append_only() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $bad$ BEGIN RETURN NEW; END $bad$")) {
                c.setAutoCommit(false);
                s.execute(mutation);
                String altered = ImportCatalog.read(c, S);
                assertNotEquals(ImportJson.JSON.readTree(ImportCatalog.resource("knowledge-import-catalog.json")),
                        ImportJson.JSON.readTree(altered), mutation);
                c.rollback();
                c.setAutoCommit(true);
                ImportCatalog.requireReady(data, S);
            }
            // Image rollback is retention-only: old manual SQL writes keep working without touching import tables.
            s.execute("UPDATE " + S
                    + ".knowledge_source_revision SET draft_save_sequence=draft_save_sequence+1,version=version+1 WHERE id='"
                    + revision + "'");
            assertEquals(bodies, oldBodies(c));
            assertThrows(SQLException.class, () -> s.execute(sql("knowledge-import-expand.sql")));
            s.execute("ROLLBACK");
            ImportCatalog.requireReady(data, S);
        }
    }
    @Test
    void failedExpansionTransactionLeavesNoPartialTables() throws Exception {
        String other = "test_gov002_c_" + UUID.randomUUID().toString().replace("-", "");
        GovernanceHttpFixture.createModel(other);
        try (var c = data.getConnection(); var s = c.createStatement()) {
            String broken = ImportCatalog.resource("knowledge-import-expand.sql").replace("__SCHEMA__", other).replace(
                    "CREATE FUNCTION " + other + ".ki_append_only()",
                    "SELECT no_such_import_fixture_function();\nCREATE FUNCTION " + other + ".ki_append_only()");
            assertThrows(SQLException.class, () -> s.execute(broken));
            s.execute("ROLLBACK");
            try (var r = s.executeQuery(
                    "SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='"
                            + other + "' AND c.relname LIKE 'knowledge_import_%'")) {
                r.next();
                assertEquals(0, r.getInt(1));
            }
        }
    }
    @Test
    void privateTablesDenyUnprivilegedBrowserAndRuntimeFixtureHasNoSuperPowers() throws Exception {
        String target = "test_gov002_c_" + UUID.randomUUID().toString().replace("-", "");
        GovernanceHttpFixture.createModel(target);
        try (var c = data.getConnection(); var s = c.createStatement()) {
            s.execute(ImportCatalog.resource("knowledge-import-expand.sql").replace("__SCHEMA__", target));
            try (var r = s.executeQuery(
                    "SELECT NOT rolsuper AND NOT rolcreatedb AND NOT rolcreaterole AND NOT rolbypassrls FROM pg_roles WHERE rolname=current_user")) {
                r.next();
                assertTrue(r.getBoolean(1));
            }
        }
        try (var c = DriverManager.getConnection(System.getenv("IOTLAB_TEST_DB_URL"), "test_import_browser",
                "TEST_ONLY_IMPORT_BROWSER"); var s = c.createStatement()) {
            for (String table : List.of("session", "document", "revision_snapshot")) {
                SQLException failure = assertThrows(SQLException.class,
                        () -> s.executeQuery("SELECT * FROM " + target + ".knowledge_import_" + table));
                assertEquals("42501", failure.getSQLState());
            }
        }
    }
}
