package ctu.project.duricare.knowledge.importing.repository;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import org.springframework.jdbc.datasource.DriverManagerDataSource;

import ctu.project.duricare.knowledge.governance.GovernanceHttpFixture;

/** Synthetic local rows only. No application startup, scheduler or provider beans. */
final class ImportCatalogPgFixture {
    static DriverManagerDataSource data() {
        return new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"),
                System.getenv("IOTLAB_TEST_DB_USERNAME"), System.getenv("IOTLAB_TEST_DB_PASSWORD"));
    }
    static void create(String schema) throws Exception {
        GovernanceHttpFixture.createModel(schema);
        try (var c = data().getConnection(); var s = c.createStatement()) {
            s.execute(ImportCatalog.resource("knowledge-import-expand.sql").replace("__SCHEMA__", schema));
            c.setAutoCommit(false);
            UUID source = UUID.randomUUID(), revision = UUID.randomUUID(), session = UUID.randomUUID(),
                    document = UUID.randomUUID();
            String hash = "a".repeat(64), text = "TEST Vietnamese – 2 giờ; <30%";
            s.execute("INSERT INTO " + schema
                    + ".app_user(id,email,password_hash,role,created_at,enabled) VALUES(7001,'test-import@example.invalid','TEST_ONLY','ADMIN',clock_timestamp(),true)");
            s.execute("INSERT INTO " + schema
                    + ".knowledge_source(id,owner_user_id,created_at,updated_at,version) VALUES('" + source
                    + "',7001,clock_timestamp(),clock_timestamp(),0)");
            s.execute("INSERT INTO " + schema
                    + ".knowledge_source_revision(id,source_id,revision_number,status,version,metadata,created_at,updated_at,draft_save_sequence) VALUES('"
                    + revision + "','" + source
                    + "',1,'DRAFT',0,'{\"title\":\"TEST preserved import\",\"sourceType\":\"OTHER\",\"proposedTier\":\"UNKNOWN\"}',clock_timestamp(),clock_timestamp(),0)");
            s.execute("UPDATE " + schema + ".knowledge_source SET latest_revision_id='" + revision + "' WHERE id='"
                    + source + "'");
            s.execute("INSERT INTO " + schema
                    + ".knowledge_import_session(id,owner_user_id,state,version,created_at,expires_at,purge_after,file_info,preview) VALUES('"
                    + session + "',7001,'READY',0,now(),now(),now(),'{\"sha256\":\"" + hash + "\"}','{}')");
            s.execute("INSERT INTO " + schema
                    + ".knowledge_import_document(id,import_id,source_id,owner_user_id,file_info,original_file_sha256,parser,parser_version,normalization,extracted_text,extracted_text_sha256,segments,warnings,counters) VALUES('"
                    + document + "','" + session + "','" + source + "',7001,'{\"sha256\":\"" + hash + "\"}','" + hash
                    + "','JDK-UTF8','TEST','DURI-IMPORT-TEXT-1','" + text + "','" + hash
                    + "','[{\"locator\":\"TEST\"}]','[]','{}')");
            s.execute("INSERT INTO " + schema
                    + ".knowledge_import_revision_snapshot(id,document_id,source_id,revision_id,draft_save_sequence,actor_user_id,metadata_sha256,chunks_sha256,chunk_lineage) VALUES('"
                    + UUID.randomUUID() + "','" + document + "','" + source + "','" + revision + "',0,7001,'" + hash
                    + "','" + hash + "','[]')");
            c.commit();
        }
    }
    static Map<String, String> rows(Connection c, String schema) throws Exception {
        var result = new TreeMap<String, String>();
        try (var s = c.createStatement();
                var r = s.executeQuery(
                        "SELECT tablename FROM pg_tables WHERE schemaname='" + schema + "' ORDER BY tablename")) {
            while (r.next()) {
                String table = r.getString(1);
                try (var q = c.createStatement();
                        var x = q.executeQuery(
                                "SELECT count(*)::text||':'||md5(coalesce(string_agg(row_to_json(t)::text,E'\\n' ORDER BY row_to_json(t)::text COLLATE \"C\"),'')) FROM "
                                        + schema + "." + table + " t")) {
                    x.next();
                    result.put(table, x.getString(1));
                }
            }
        }
        return result;
    }
    static void reparse(Connection c, String schema) throws Exception {
        var definitions = new ArrayList<String[]>();
        try (var s = c.createStatement();
                var r = s.executeQuery(
                        "SELECT t.relname,k.conname,pg_get_constraintdef(k.oid,false) FROM pg_constraint k JOIN pg_class t ON t.oid=k.conrelid WHERE t.relnamespace='"
                                + schema
                                + "'::regnamespace AND t.relname LIKE 'knowledge_import_%' AND k.contype='c' ORDER BY t.relname,k.conname")) {
            while (r.next()) {
                definitions.add(new String[]{r.getString(1), r.getString(2), r.getString(3)});
            }
        }
        try (var s = c.createStatement()) {
            for (var d : definitions) {
                s.execute("ALTER TABLE " + schema + "." + d[0] + " DROP CONSTRAINT " + d[1]);
                s.execute("ALTER TABLE " + schema + "." + d[0] + " ADD CONSTRAINT " + d[1] + " " + d[2]);
            }
        }
    }
}
