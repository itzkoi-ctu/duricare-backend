package ctu.project.duricare.knowledge.importing.service;

import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;
import java.util.UUID;

import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.knowledge.importing.dto.ImportDtos;
import ctu.project.duricare.knowledge.importing.exception.ImportFailure;

/** Import-only parsing/canonicalization; never changes the publication codec. */
public final class ImportJson {
    public static final JsonMapper JSON = JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT).disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .build();
    private ImportJson() {
    }

    public static <T> T read(byte[] bytes, Class<T> type) {
        if (bytes.length > ImportPolicy.JSON_BYTES) {
            throw new ImportFailure(413, "request_too_large");
        }
        try {
            if (type == ImportDtos.PreviewSession.class || type == ImportDtos.ConfirmReceipt.class) {
                var tree = JSON.readTree(bytes);
                completeLegacyRevisionFields(tree);
                return JSON.treeToValue(tree, type);
            }
            return JSON.readValue(bytes, type);
        } catch (ImportFailure failure) {
            throw failure;
        } catch (RuntimeException invalid) {
            throw new ImportFailure(400, "invalid_request");
        }
    }
    private static void completeLegacyRevisionFields(JsonNode node) {
        if (node.isObject()) {
            var object = (ObjectNode) node;
            if (object.has("revisionNumber") && object.has("metadata") && object.has("chunks")) {
                if (!object.has("origin")) {
                    object.putNull("origin");
                }
                if (!object.has("originHash")) {
                    object.putNull("originHash");
                }
                if (!object.has("originReviewStatus")) {
                    object.put("originReviewStatus", "LEGACY");
                }
            }
        }
        for (var child : node) {
            completeLegacyRevisionFields(child);
        }
    }
    public static String encode(Object value) {
        return canonical(value);
    }
    /** Wire-only lexical checks; the general codec also decodes retained receipts. */
    public static ImportDtos.ConfirmRequest confirm(byte[] bytes) {
        try {
            // Reject -0 as an integer token, including before Jackson normalizes it.
            boolean string = false, escape = false;
            StringBuilder token = new StringBuilder();
            String raw = new String(bytes, StandardCharsets.UTF_8);
            for (int i = 0; i <= raw.length(); i++) {
                char c = i == raw.length() ? ' ' : raw.charAt(i);
                if (string) {
                    if (escape) {
                        escape = false;
                    } else if (c == '\\') {
                        escape = true;
                    } else if (c == '"') {
                        string = false;
                    }
                    continue;
                }
                if (c == '"') {
                    string = true;
                    continue;
                }
                if (c == '-' || c >= '0' && c <= '9' || c == '.' || c == 'e' || c == 'E' || c == '+') {
                    token.append(c);
                } else if (!token.isEmpty()) {
                    if (token.toString().equals("-0")) {
                        throw new ImportFailure(400, "invalid_request");
                    }
                    token.setLength(0);
                }
            }
            var tree = JSON.readTree(bytes);
            checkUuid(tree, "requestId");
            for (String key : List.of("chunks", "bindings")) {
                if (tree.has(key) && tree.get(key).isArray()) {
                    for (var item : tree.get(key)) {
                        checkUuid(item, "clientChunkKey");
                    }
                }
            }
            // A new optional origin member must preserve strict checks for existing required fields.
            var object = (ObjectNode) tree;
            if (!object.has("origin")) {
                object.putNull("origin");
            }
            var result = read(JSON.writeValueAsBytes(object), ImportDtos.ConfirmRequest.class);
            canonical(result);
            return result;
        } catch (ImportFailure failure) {
            throw failure;
        } catch (RuntimeException bad) {
            throw new ImportFailure(400, "invalid_request");
        }
    }
    private static void checkUuid(JsonNode node, String key) {
        if (node == null || !node.has(key) || !node.get(key).isString()
                || !node.get(key).asString().matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) {
            throw new ImportFailure(400, "invalid_request");
        }
    }
    public static String digest(String domain, Object value) {
        return ImportPolicy.sha(domain + "\n" + canonical(value));
    }
    public static String requestDigest(UUID importId, long actorId, ImportDtos.ConfirmRequest request) {
        var value = new LinkedHashMap<String, Object>();
        value.put("importId", importId);
        value.put("actorId", actorId);
        var fields = record(request);
        if (request.origin() == null || request.origin().isNull()) {
            fields.remove("origin");
        }
        value.putAll(fields);
        return digest("DURI-IMPORT-REQUEST-1", value);
    }
    public static String metadataDigest(Object metadata) {
        return digest("DURI-IMPORT-METADATA-1", metadata);
    }
    public static String chunksDigest(Object chunks) {
        return digest("DURI-IMPORT-CHUNKS-1", chunks);
    }

    private static Map<String, Object> record(Object value) {
        if (value == null || !value.getClass().isRecord()) {
            throw new ImportFailure(400, "invalid_request");
        }
        var result = new LinkedHashMap<String, Object>();
        try {
            for (RecordComponent field : value.getClass().getRecordComponents()) {
                result.put(field.getName(), field.getAccessor().invoke(value));
            }
            if (value instanceof ImportDtos.ConfirmRequest request
                    && (request.origin() == null || request.origin().isNull())) {
                result.remove("origin");
            }
        } catch (ReflectiveOperationException invalid) {
            throw new IllegalStateException("Import record codec failed");
        }
        return result;
    }
    private static String canonical(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof JsonNode node) {
            return canonical(JSON.convertValue(node, Object.class));
        }
        if (value instanceof UUID || value instanceof Instant || value instanceof Enum<?>) {
            return canonical(value.toString());
        }
        if (value instanceof String s) {
            ImportPolicy.validUnicode(s);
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
        if (value instanceof Integer || value instanceof Long || value instanceof Boolean) {
            return value.toString();
        }
        if (value.getClass().isRecord()) {
            return canonical(record(value));
        }
        if (value instanceof Map<?, ?> map) {
            var join = new StringJoiner(",", "{", "}");
            map.forEach((k, v) -> {
                if (!(k instanceof String)) {
                    throw new ImportFailure(400, "invalid_request");
                }
                join.add(canonical(k) + ":" + canonical(v));
            });
            return join.toString();
        }
        if (value instanceof Collection<?> list) {
            var join = new StringJoiner(",", "[", "]");
            list.forEach(v -> join.add(canonical(v)));
            return join.toString();
        }
        throw new ImportFailure(400, "invalid_request");
    }
    public static byte[] bytes(Object value) {
        return encode(value).getBytes(StandardCharsets.UTF_8);
    }
}
