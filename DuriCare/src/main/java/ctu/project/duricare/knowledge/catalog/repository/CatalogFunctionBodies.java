package ctu.project.duricare.knowledge.catalog.repository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;

import ctu.project.duricare.knowledge.publication.service.PublicationCanonical;
import ctu.project.duricare.knowledge.publication.service.PublicationJson;

/** Compact transport only: every catalog predicate still runs on every call. */
final class CatalogFunctionBodies {
    private static final String BODY = "replace(p.prosrc,chr(13)||chr(10),chr(10))";
    private static final String FINGERPRINT = "pg_catalog.encode(pg_catalog.sha256(pg_catalog.convert_to(" + BODY
            + ",'UTF8')),'hex')";

    private CatalogFunctionBodies() {
    }

    static String query(String query) {
        int first = query.indexOf(BODY);
        if (first < 0 || query.indexOf(BODY, first + BODY.length()) >= 0) {
            throw new IllegalStateException("Unexpected publication function-body projection");
        }
        return query.substring(0, first) + FINGERPRINT + query.substring(first + BODY.length());
    }

    static JsonNode expected(JsonNode catalog) {
        var copy = catalog.deepCopy();
        if (!(copy.path("functions") instanceof ArrayNode functions)) {
            throw new IllegalStateException("Missing expected publication functions");
        }
        for (var function : functions) {
            if (!(function instanceof ArrayNode row) || row.size() != 12 || !row.path(1).isString()) {
                throw new IllegalStateException("Unexpected expected publication function shape");
            }
            row.set(1, PublicationJson.textNode(sha256(row.path(1).asString())));
        }
        return copy;
    }

    static String sha256(String body) {
        try {
            // Matches the existing catalog's sole permitted newline normalization.
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(body.replace("\r\n", "\n").getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("SHA-256 unavailable", unavailable);
        }
    }
}
