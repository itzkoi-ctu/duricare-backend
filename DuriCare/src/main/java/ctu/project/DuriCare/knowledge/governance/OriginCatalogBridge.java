package ctu.project.DuriCare.knowledge.governance;

import org.springframework.jdbc.core.JdbcTemplate;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.regex.Pattern;

/** Selects reviewed successor verifiers while retaining legacy function bytes. */
final class OriginCatalogBridge {
    private OriginCatalogBridge() { }

    static boolean expanded(JdbcTemplate jdbc, String schema) {
        return new OriginService(jdbc, schema).expanded();
    }

    static String bodyHash(String schema, String name) {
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
        String text = PublicationCatalogReadiness.resource(resource)
                .replace("\r\n", "\n").replace("__SCHEMA__", schema);
        var matcher = Pattern.compile("CREATE FUNCTION " + Pattern.quote(schema + "." + name)
                + ".*?" + Pattern.quote(delimiter) + "(.*?)" + Pattern.quote(delimiter), Pattern.DOTALL).matcher(text);
        if (!matcher.find()) throw new IllegalStateException("Missing origin verifier");
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(matcher.group(1).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
