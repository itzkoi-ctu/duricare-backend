package ctu.project.duricare.knowledge.catalog.repository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;

/** Exact successor verifier binding; neither executes SQL nor caches database readiness. */
final class PublicationCanonicalCatalog {
    private PublicationCanonicalCatalog() {
    }

    static String verifierHash(String schema) {
        String source = PublicationCatalogReadiness.resource("db/knowledge-publication-canonical-functions.sql")
                .replace("__SCHEMA__", schema);
        var matcher = Pattern.compile(Pattern.quote("$canonical_catalog$") + "(.*?)"
                + Pattern.quote("$canonical_catalog$"), Pattern.DOTALL).matcher(source);
        if (!matcher.find()) {
            throw new IllegalStateException("Missing canonical successor catalog");
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("MD5")
                    .digest(matcher.group(1).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
