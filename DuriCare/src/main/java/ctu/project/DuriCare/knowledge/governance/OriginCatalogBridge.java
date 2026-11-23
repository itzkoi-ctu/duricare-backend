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
        String text = PublicationCatalogReadiness.resource("db/knowledge-origin-verifiers.sql").replace("__SCHEMA__", schema);
        var matcher = Pattern.compile("CREATE FUNCTION " + Pattern.quote(schema + "." + name)
                + ".*?\\$origin_bridge\\$(.*?)\\$origin_bridge\\$", Pattern.DOTALL).matcher(text);
        if (!matcher.find()) throw new IllegalStateException("Missing origin verifier");
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(matcher.group(1).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
