package ctu.project.duricare.knowledge.importing.ai.repository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.jdbc.core.JdbcTemplate;

import ctu.project.duricare.knowledge.importing.ai.exception.AiFailure;
import ctu.project.duricare.knowledge.importing.service.ImportJson;

/** Read-only exact catalog comparison. No repair, DDL or row/document reads. */
public final class AiCatalog {
    private AiCatalog() {
    }
    public static String identifier(String s) {
        if (s == null || !s.matches("[a-z_][a-z0-9_]{0,62}")) {
            throw new AiFailure(503, "ai_schema_not_ready");
        }
        return s;
    }
    public static String resource(String file) {
        try (var in = AiCatalog.class.getResourceAsStream("/db/" + file)) {
            if (in == null) {
                throw new AiFailure(503, "ai_schema_not_ready");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new AiFailure(503, "ai_schema_not_ready");
        }
    }
    public static String read(JdbcTemplate jdbc, String schema) {
        identifier(schema);
        String sql = resource("knowledge-import-ai-catalog.sql").replace("__AI_SCHEMA__", schema);
        String value = jdbc.queryForObject(sql, String.class);
        return value == null ? "null" : value.replace(schema, "__AI_SCHEMA__");
    }
    public static void require(JdbcTemplate jdbc, String schema) {
        try {
            var actual = ImportJson.JSON.readTree(read(jdbc, schema));
            var expected = ImportJson.JSON.readTree(resource("knowledge-import-ai-catalog.json"));
            if (!actual.equals(expected)) {
                throw new AiFailure(503, "ai_schema_not_ready");
            }
        } catch (RuntimeException unavailable) {
            throw new AiFailure(503, "ai_schema_not_ready");
        }
    }
}
