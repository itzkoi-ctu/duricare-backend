package ctu.project.duricare.knowledge.importing.ai.service;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.StringJoiner;

import tools.jackson.databind.JsonNode;

import ctu.project.duricare.knowledge.importing.ai.exception.AiFailure;
import ctu.project.duricare.knowledge.importing.service.ImportJson;

/** KIA-CANON-2. Deliberately independent of existing import/publication hashes. */
public final class AiCanonical {
    private static final long SAFE = 9007199254740991L;
    private static final Set<String> DOMAINS = Set.of("EXTRACTION", "BLOCK_MAP", "SELECTION", "CREATE_REQUEST",
            "ADMISSION", "RESULT", "BUFFER", "APPLY", "POLICY");
    private AiCanonical() {
    }
    public static JsonNode parse(byte[] bytes, int maxBytes) {
        if (bytes.length > maxBytes) {
            throw new AiFailure(413, "request_too_large");
        }
        try {
            String text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
            if (text.startsWith("\ufeff")) {
                throw new AiFailure(400, "invalid_request");
            }
            boolean quoted = false, escape = false;
            int depth = 0;
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (quoted) {
                    if (escape) {
                        escape = false;
                    } else if (c == '\\') {
                        escape = true;
                    } else if (c == '"') {
                        quoted = false;
                    }
                } else if (c == '"') {
                    quoted = true;
                } else if (c == '{' || c == '[') {
                    if (++depth > 64) {
                        throw new AiFailure(400, "invalid_request");
                    }
                } else if (c == '}' || c == ']') {
                    depth--;
                } else if (c == '-' || Character.isDigit(c)) {
                    int end = i + 1;
                    while (end < text.length() && ",]} \t\r\n".indexOf(text.charAt(end)) < 0) {
                        end++;
                    }
                    String token = text.substring(i, end);
                    if (!token.matches("(?:0|-[1-9][0-9]*|[1-9][0-9]*)")) {
                        throw new AiFailure(400, "invalid_request");
                    }
                    long n = Long.parseLong(token);
                    if (n < -SAFE || n > SAFE) {
                        throw new AiFailure(400, "invalid_request");
                    }
                    i = end - 1;
                }
            }
            JsonNode node = ImportJson.JSON.readTree(bytes);
            canonical(node); // validates all keys, values and integer bounds after strict duplicate decoding.
            return node;
        } catch (AiFailure failure) {
            throw failure;
        } catch (RuntimeException | CharacterCodingException invalid) {
            throw new AiFailure(400, "invalid_request");
        }
    }
    public static String canonical(Object value) {
        JsonNode node = value instanceof JsonNode n ? n : ImportJson.JSON.valueToTree(value);
        return emit(node);
    }
    private static String emit(JsonNode node) {
        if (node == null || node.isNull()) {
            return "null";
        }
        if (node.isString()) {
            return quote(node.asString());
        }
        if (node.isBoolean()) {
            return node.asBoolean() ? "true" : "false";
        }
        if (node.isIntegralNumber()) {
            long n = node.longValue();
            if (!node.canConvertToLong() || n < -SAFE || n > SAFE) {
                throw new AiFailure(400, "invalid_request");
            }
            return Long.toString(n);
        }
        if (node.isArray()) {
            var join = new StringJoiner(",", "[", "]");
            node.forEach(x -> join.add(emit(x)));
            return join.toString();
        }
        if (node.isObject()) {
            List<String> keys = new ArrayList<>();
            node.properties().forEach(e -> keys.add(e.getKey()));
            keys.sort(AiCanonical::scalarCompare);
            var join = new StringJoiner(",", "{", "}");
            keys.forEach(k -> join.add(quote(k) + ":" + emit(node.get(k))));
            return join.toString();
        }
        throw new AiFailure(400, "invalid_request");
    }
    private static int scalarCompare(String a, String b) {
        int i = 0, j = 0;
        while (i < a.length() && j < b.length()) {
            int x = a.codePointAt(i), y = b.codePointAt(j);
            if (x != y) {
                return Integer.compare(x, y);
            }
            i += Character.charCount(x);
            j += Character.charCount(y);
        }
        return Integer.compare(a.length() - i, b.length() - j);
    }
    public static void unicode(String s) {
        if (s == null) {
            throw new AiFailure(400, "invalid_request");
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == 0 || Character.isLowSurrogate(c)) {
                throw new AiFailure(400, "invalid_request");
            }
            if (Character.isHighSurrogate(c) && (++i >= s.length() || !Character.isLowSurrogate(s.charAt(i)))) {
                throw new AiFailure(400, "invalid_request");
            }
        }
    }
    private static String quote(String s) {
        unicode(s);
        var b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"', '\\' -> b.append('\\').append(c);
                case '\b' -> b.append("\\b");
                case '\t' -> b.append("\\t");
                case '\n' -> b.append("\\n");
                case '\f' -> b.append("\\f");
                case '\r' -> b.append("\\r");
                default -> {
                    if (c < 32) {
                        b.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        b.append(c);
                    }
                }
            }
        }
        return b.append('"').toString();
    }
    public static byte[] bytes(Object value) {
        return canonical(value).getBytes(StandardCharsets.UTF_8);
    }
    public static String hash(String domain, Object value) {
        if (!DOMAINS.contains(domain)) {
            throw new IllegalArgumentException("Unknown canonical domain");
        }
        return sha(("KIA-1:" + domain + "\n" + canonical(value)).getBytes(StandardCharsets.UTF_8));
    }
    public static String sha(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
    public static String textHash(String text) {
        unicode(text);
        return sha(text.getBytes(StandardCharsets.UTF_8));
    }
    public static void fields(JsonNode node, String... expected) {
        if (node == null || !node.isObject()) {
            throw new AiFailure(400, "invalid_request");
        }
        Set<String> actual = new HashSet<>();
        node.properties().forEach(e -> actual.add(e.getKey()));
        if (!actual.equals(Set.of(expected))) {
            throw new AiFailure(400, "invalid_request");
        }
    }
}
