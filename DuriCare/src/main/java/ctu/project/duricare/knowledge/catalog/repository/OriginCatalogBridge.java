package ctu.project.duricare.knowledge.catalog.repository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;

import org.springframework.jdbc.core.JdbcTemplate;

import ctu.project.duricare.knowledge.governance.service.OriginService;

/** Selects reviewed successor verifiers while retaining legacy function bytes. */
public final class OriginCatalogBridge {
    private OriginCatalogBridge() {
    }

    public static boolean expanded(JdbcTemplate jdbc, String schema) {
        return new OriginService(jdbc, schema).expanded();
    }

    public static String compatibleBodyHash(String schema, String name) {
        if (!name.equals("korg_schema_problem") && !name.equals("korg2_schema_problem")) {
            return bodyHash(schema, name);
        }
        return hashFrom(schema, name, "db/postgres-catalog-compat-expand.sql", "$origin_bridge$");
    }

    public static boolean reviewedHash(String schema, String name, String actual) {
        return bodyHash(schema, name).equals(actual) || compatibleBodyHash(schema, name).equals(actual);
    }

    public static String bodyHash(String schema, String name) {
        String resource;
        String delimiter;
        switch (name) {
            case "korg_public_hash", "korg_guard", "korg_required" -> {
                resource = "db/knowledge-origin-expand.sql";
                delimiter = "$body$";
            }
            case "korg_schema_problem", "korg2_schema_problem" -> {
                resource = "db/knowledge-origin-verifiers.sql";
                delimiter = "$origin_bridge$";
            }
            default -> throw new IllegalArgumentException("Unknown origin guard");
        }
        return hashFrom(schema, name, resource, delimiter);
    }

    private static String hashFrom(String schema, String name, String resource, String delimiter) {
        String text = PublicationCatalogReadiness.resource(resource).replace("\r\n", "\n").replace("__SCHEMA__",
                schema);
        var matcher = Pattern.compile("(?m)^CREATE (?:OR REPLACE )?FUNCTION " + Pattern.quote(schema + "." + name)
                + ".*?" + Pattern.quote(delimiter) + "(.*?)" + Pattern.quote(delimiter), Pattern.DOTALL).matcher(text);
        if (!matcher.find()) {
            throw new IllegalStateException("Missing origin verifier");
        }
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("MD5").digest(matcher.group(1).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
