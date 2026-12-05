package ctu.project.duricare.knowledge.publication.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;
import java.util.UUID;

import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.knowledge.publication.exception.PublicationException;

/**
 * DURI-PUB-C14N-1: insertion order is deliberate; never JSONB lexical order.
 */
public final class PublicationCanonical {
    private PublicationCanonical() {
    }

    public static String encode(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof UUID id) {
            return encode(id.toString());
        }
        if (value instanceof String text) {
            var out = new StringBuilder("\"");
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (Character.isHighSurrogate(c)) {
                    if (i + 1 >= text.length() || !Character.isLowSurrogate(text.charAt(i + 1))) {
                        throw PublicationException.invalid();
                    }
                    out.append(c).append(text.charAt(++i));
                } else if (Character.isLowSurrogate(c)) {
                    throw PublicationException.invalid();
                } else if (c == '"' || c == '\\') {
                    out.append('\\').append(c);
                } else if (c < 32) {
                    out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                } else {
                    out.append(c);
                }
            }
            return out.append('"').toString();
        }
        if (value instanceof Boolean || value instanceof Integer || value instanceof Long) {
            return value.toString();
        }
        if (value instanceof Map<?, ?> map) {
            var join = new StringJoiner(",", "{", "}");
            map.forEach((key, item) -> join.add(encode((String) key) + ":" + encode(item)));
            return join.toString();
        }
        if (value instanceof Collection<?> list) {
            var join = new StringJoiner(",", "[", "]");
            list.forEach(item -> join.add(encode(item)));
            return join.toString();
        }
        throw new IllegalArgumentException("Unsupported canonical type");
    }

    public static String hash(String value) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public static LinkedHashMap<String, Object> object(Object... pairs) {
        var result = new LinkedHashMap<String, Object>();
        for (int i = 0; i < pairs.length; i += 2) {
            result.put((String) pairs[i], pairs[i + 1]);
        }
        return result;
    }

    static final JsonMapper JSON = JsonMapper.builder().build();
}
