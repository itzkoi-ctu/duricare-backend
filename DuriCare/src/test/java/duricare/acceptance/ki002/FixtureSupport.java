package duricare.acceptance.ki002;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import tools.jackson.databind.json.JsonMapper;

/** Exact local fixture boundary; no discovery of credentials or environment files. */
public final class FixtureSupport {
    private FixtureSupport() {
    }
    static final JsonMapper JSON = JsonMapper.builder().build();
    static String env(String key) {
        String v = System.getenv(key);
        if (v == null || v.isBlank()) {
            throw new IllegalStateException("Missing fixture setting: " + key);
        }
        return v;
    }
    static void guard() {
        if (!"TEST_ONLY_KNOWLEDGE_IMPORT_002".equals(System.getenv("KI002_FIXTURE"))) {
            throw new IllegalStateException("Fixture-only command");
        }
        if (!env("DB_URL").equals("jdbc:postgresql://127.0.0.1:5432/knowledge_import_test")) {
            throw new IllegalStateException("Exact isolated loopback target required");
        }
        if (!env("DB_SCHEMA").matches("test_ki002_[a-f0-9]{16}")) {
            throw new IllegalStateException("Owned fixture schema required");
        }
        if (!env("DB_USERNAME").equals("test_ki002_runtime")) {
            throw new IllegalStateException("Owned fixture role required");
        }
        for (String flag : List.of("KNOWLEDGE_PUBLICATION_API_ENABLED", "KNOWLEDGE_PUBLICATION_WORKER_ENABLED",
                "KNOWLEDGE_PUBLICATION_ACTIVATION_ENABLED", "KNOWLEDGE_GOVERNED_RETRIEVAL_ENABLED")) {
            if (!"false".equals(System.getenv(flag))) {
                throw new IllegalStateException("Unrelated gate must stay OFF: " + flag);
            }
        }
    }
    static Connection connection() throws SQLException {
        guard();
        return DriverManager.getConnection(env("DB_URL"), env("DB_USERNAME"), env("DB_PASSWORD"));
    }
    static Map<String, Object> properties() throws Exception {
        var excluded = new TreeSet<String>();
        var imports = FixtureSupport.class.getClassLoader()
                .getResources("META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports");
        while (imports.hasMoreElements()) {
            try (var in = imports.nextElement().openStream()) {
                for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                    if (line.strip().startsWith("org.springframework.ai.")) {
                        excluded.add(line.strip());
                    }
                }
            }
        }
        var p = new LinkedHashMap<String, Object>();
        p.put("spring.autoconfigure.exclude", String.join(",", excluded));
        p.put("spring.jpa.hibernate.ddl-auto", "validate");
        p.put("spring.sql.init.mode", "never");
        p.put("spring.jpa.open-in-view", "false");
        p.put("spring.security.user.password", "TEST_UNUSED_NO_BASIC_AUTH");
        p.put("server.address", "127.0.0.1");
        p.put("server.port", env("KI002_PORT"));
        p.put("cors.allowed-origins", "http://127.0.0.1:5173");
        p.put("auth.csrf-cookie-secure", "false");
        p.put("auth.cookie-same-site", "Lax");
        p.put("jwt.secret", env("JWT_SECRET"));
        p.put("jwt.allow-ephemeral-key", "false");
        p.put("spring.datasource.url", env("DB_URL"));
        p.put("spring.datasource.username", env("DB_USERNAME"));
        p.put("spring.datasource.password", env("DB_PASSWORD"));
        p.put("spring.jpa.properties.hibernate.default_schema", env("DB_SCHEMA"));
        p.put("spring.datasource.hikari.maximum-pool-size", "5");
        return p;
    }
    static Path state() {
        return Path.of(env("KI002_STATE"));
    }
    static void write(String name, Object value) throws Exception {
        if (!name.matches("[a-z0-9-]+")) {
            throw new IllegalArgumentException("Fixture artifact name");
        }
        Files.write(state().resolve(name + ".json"), JSON.writeValueAsBytes(value));
        Files.setPosixFilePermissions(state().resolve(name + ".json"), PosixFilePermissions.fromString("rw-------"));
    }
    static String schema() {
        guard();
        return env("DB_SCHEMA");
    }
    static void sqlResource(String name) throws Exception {
        if (!Set.of("expert-phase1a.sql", "knowledge-phase1b1.sql", "knowledge-gov002.sql",
                "knowledge-import-precheck.sql", "knowledge-import-expand.sql", "knowledge-import-postcheck.sql")
                .contains(name)) {
            throw new IllegalArgumentException("Fixture SQL allowlist");
        }
        try (var in = Objects.requireNonNull(FixtureSupport.class.getResourceAsStream("/db/" + name));
                var c = connection();
                var s = c.createStatement()) {
            s.execute(new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("__SCHEMA__", schema()));
        }
    }
    static Map<String, Object> inventory() throws Exception {
        try (var c = connection();
                var s = c.prepareStatement(
                        "SELECT json_build_object('tables',count(*),'importTables',count(*) FILTER(WHERE tablename LIKE 'knowledge_import_%'))::text FROM pg_tables WHERE schemaname=?")) {
            s.setString(1, schema());
            try (var r = s.executeQuery()) {
                r.next();
                return JSON.readValue(r.getString(1), Map.class);
            }
        }
    }
    static Map<String, String> historicalHashes() throws Exception {
        var hashes = new TreeMap<String, String>();
        try (var c = connection();
                var s = c.prepareStatement(
                        "SELECT tablename FROM pg_tables WHERE schemaname=? AND tablename NOT LIKE 'knowledge_import_%' ORDER BY tablename")) {
            s.setString(1, schema());
            try (var tables = s.executeQuery()) {
                while (tables.next()) {
                    String table = tables.getString(1);
                    if (!table.matches("[a-z_][a-z0-9_]*")) {
                        throw new IllegalStateException("Fixture table identifier");
                    }
                    try (var query = c.createStatement();
                            var rows = query.executeQuery(
                                    "SELECT md5(coalesce(string_agg(row_to_json(t)::text,E'\\n' ORDER BY row_to_json(t)::text),'')) FROM "
                                            + schema() + "." + table + " t")) {
                        rows.next();
                        hashes.put("table:" + table, rows.getString(1));
                    }
                }
            }
            try (var query = c.prepareStatement(
                    "SELECT p.oid::regprocedure::text,md5(p.prosrc) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname=? AND p.proname NOT LIKE 'ki_%' ORDER BY 1")) {
                query.setString(1, schema());
                try (var functions = query.executeQuery()) {
                    while (functions.next()) {
                        hashes.put("function:" + functions.getString(1), functions.getString(2));
                    }
                }
            }
        }
        return hashes;
    }
}
