package ctu.project.duricare.knowledge.importing.repository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;

import org.springframework.jdbc.datasource.DataSourceUtils;

import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.service.ImportJson;

/** Read-only exact catalog contract, including guards/ACL. Never invokes unknown verifiers. */
public final class ImportCatalog {
    private ImportCatalog() {
    }
    public static String resource(String name) {
        try (var in = ImportCatalog.class.getResourceAsStream("/db/" + name)) {
            if (in == null) {
                throw new IllegalStateException("Missing import catalog resource");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read import catalog resource");
        }
    }
    public static String read(DataSource source, String schema) {
        Connection c = DataSourceUtils.getConnection(source);
        try {
            return read(c, schema);
        } catch (SQLException failure) {
            throw new ImportFailure(503, "import_schema_not_ready");
        } finally {
            DataSourceUtils.releaseConnection(c, source);
        }
    }
    public static String read(Connection c, String schema) throws SQLException {
        if (!schema.matches("[a-z_][a-z0-9_]{0,62}")) {
            throw new ImportFailure(503, "import_schema_not_ready");
        }
        boolean own = c.getAutoCommit();
        String prior = null;
        try {
            if (own) {
                c.setAutoCommit(false);
            }
            try (var s = c.createStatement(); var r = s.executeQuery("SELECT current_setting('search_path')")) {
                r.next();
                prior = r.getString(1);
            }
            try (var s = c.createStatement()) {
                s.execute("SET LOCAL search_path=pg_catalog");
            }
            try (var s = c.createStatement();
                    var r = s.executeQuery(
                            resource("knowledge-import-catalog-readonly.sql").replace("__SCHEMA__", schema))) {
                if (!r.next()) {
                    throw new SQLException("Missing import catalog");
                }
                return r.getString(1);
            }
        } finally {
            try {
                if (prior != null) {
                    try (var s = c.prepareStatement("SELECT set_config('search_path',?,true)")) {
                        s.setString(1, prior);
                        s.execute();
                    }
                }
                if (own) {
                    c.commit();
                }
            } catch (SQLException failure) {
                if (own) {
                    c.rollback();
                }
                throw failure;
            } finally {
                if (own) {
                    c.setAutoCommit(true);
                }
            }
        }
    }
    public static void requireReady(DataSource source, String schema) {
        try {
            var expected = ImportJson.JSON.readTree(resource("knowledge-import-catalog.json"));
            var actual = ImportJson.JSON.readTree(read(source, schema));
            if (!expected.equals(ImportCatalogRepresentations.canonicalCatalog(actual))) {
                throw new ImportFailure(503, "import_schema_not_ready");
            }
        } catch (ImportFailure e) {
            throw e;
        } catch (RuntimeException failure) {
            throw new ImportFailure(503, "import_schema_not_ready");
        }
    }
}
