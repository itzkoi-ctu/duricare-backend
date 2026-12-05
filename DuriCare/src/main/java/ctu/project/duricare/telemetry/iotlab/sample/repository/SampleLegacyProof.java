package ctu.project.duricare.telemetry.iotlab.sample.repository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

import ctu.project.duricare.telemetry.iotlab.sample.exception.SampleFailure;
import ctu.project.duricare.telemetry.iotlab.sample.service.SampleCodec;

/** Deployment-pinned metadata, independent of current_user and without old receipt data access. */
public final class SampleLegacyProof {
    private final JsonNode expected;
    private final String receiptSchema;
    private SampleLegacyProof(JsonNode expected) {
        this(expected, "duricare_source_ops");
    }
    private SampleLegacyProof(JsonNode expected, String receiptSchema) {
        this.expected = expected;
        this.receiptSchema = receiptSchema;
    }
    static SampleLegacyProof load(Path path, String hash, String schema, String database) {
        try {
            if (!path.isAbsolute() || !hash.matches("[0-9a-f]{64}") || Files.size(path) > 131072) {
                throw new IllegalArgumentException();
            }
            byte[] bytes = Files.readAllBytes(path);
            if (!SampleCodec.sha(new String(bytes, StandardCharsets.UTF_8)).equals(hash)) {
                throw new IllegalArgumentException();
            }
            var n = SampleCodec.readTree(bytes);
            if (!n.isObject()
                    || !Set.copyOf(n.propertyNames())
                            .equals(Set.of("format", "schema", "database", "legacyRole", "catalog"))
                    || !"RR-1".equals(n.path("format").asString()) || !schema.equals(n.path("schema").asString())
                    || !database.equals(n.path("database").asString())
                    || !n.path("legacyRole").asString().matches("[a-z_][a-z0-9_]{0,62}")
                    || !n.path("catalog").isObject()) {
                throw new IllegalArgumentException();
            }
            var roles = n.path("catalog").path("policyRoles");
            if (roles.size() != 2) {
                throw new IllegalArgumentException();
            }
            for (var policy : roles) {
                if (policy.path(1).size() != 1
                        || !policy.path(1).get(0).asString().equals(n.path("legacyRole").asString())) {
                    throw new IllegalArgumentException();
                }
            }
            return new SampleLegacyProof(n.path("catalog"));
        } catch (Exception e) {
            throw new IllegalStateException("ITS_SOURCE_PROOF_INVALID");
        }
    }
    static SampleLegacyProof fixture(JsonNode expected, String receiptSchema) {
        return new SampleLegacyProof(expected, receiptSchema);
    }
    static String capture(JdbcTemplate jdbc, String schema) {
        return capture(jdbc, schema, "duricare_source_ops");
    }
    static String capture(JdbcTemplate jdbc, String schema, String receiptSchema) {
        if (!schema.matches("[A-Za-z_][A-Za-z0-9_]*") || !receiptSchema.matches("[a-z_][a-z0-9_]{0,62}")) {
            throw new IllegalArgumentException();
        }
        try {
            String path = jdbc.queryForObject("SHOW search_path", String.class);
            jdbc.queryForObject("SELECT set_config('search_path','pg_catalog',true)", String.class);
            try {
                String query = new String(
                        new ClassPathResource("db/iotlab-sample-source-catalog.sql").getContentAsByteArray(),
                        StandardCharsets.UTF_8).replace("__APP_SCHEMA__", schema)
                        .replace("duricare_source_ops", receiptSchema);
                return jdbc.queryForObject(query, String.class).replace(schema + ".", "__APP_SCHEMA__.");
            } finally {
                jdbc.queryForObject("SELECT set_config('search_path',?,true)", String.class, path);
            }
        } catch (IOException e) {
            throw new IllegalStateException("ITS_SOURCE_CATALOG_MISSING");
        }
    }
    void requireReady(JdbcTemplate jdbc, String schema) {
        if (!expected.equals(SampleCodec.readTree(capture(jdbc, schema, receiptSchema)))) {
            throw new SampleFailure(503, "ITS_SCHEMA_NOT_READY");
        }
    }
}
