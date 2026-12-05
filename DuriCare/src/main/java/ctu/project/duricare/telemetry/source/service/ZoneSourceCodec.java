package ctu.project.duricare.telemetry.source.service;

import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.UUID;

import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.source.exception.ZoneSourceFailure;

/** Bounded strict ZS-1 union and deterministic ZS-CANON-1; no input coercion. */
public final class ZoneSourceCodec {
    static final JsonMapper JSON = JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    public record Command(UUID operationId, String kind, SortedMap<String, Object> body) {
        String text(String key) {
            return (String) body.get(key);
        }
        long id(String key) {
            return Long.parseLong(text(key));
        }
        Long nullableId(String key) {
            return text(key) == null ? null : id(key);
        }
        boolean bool(String key) {
            return Boolean.TRUE.equals(body.get(key));
        }
        public String canonical() {
            return ZoneSourceCodec.canonical(body);
        }
        public String hash() {
            return ZoneSourceCodec.hash(canonical());
        }
    }
    private ZoneSourceCodec() {
    }
    public static Command parse(byte[] raw) {
        if (raw == null || raw.length > 16384) {
            throw ZoneSourceFailure.invalid("$request");
        }
        JsonNode root;
        try {
            var decoder = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            root = JSON.readTree(decoder.decode(ByteBuffer.wrap(raw)).toString());
        } catch (Exception invalid) {
            throw ZoneSourceFailure.invalid("$request");
        }
        if (root == null || !root.isObject()) {
            throw ZoneSourceFailure.invalid("$request");
        }
        String kind = string(root, "kind", false), version = string(root, "contractVersion", false);
        if (!"ZS-1".equals(version)) {
            throw ZoneSourceFailure.invalid("contractVersion");
        }
        UUID operation = operation(string(root, "operationId", false));
        var required = new HashSet<>(Set.of("contractVersion", "kind", "operationId", "reason"));
        var optional = new HashSet<String>();
        switch (kind) {
            case "REGISTER_NODE" -> {
                required.addAll(Set.of("providerId", "nodeKind", "externalId"));
                optional.add("displayName");
            }
            case "REGISTER_STREAM" -> {
                required.addAll(Set.of("providerId", "externalId", "sensorType"));
                optional.addAll(Set.of("nodeId", "mqttTopic", "dataBasis"));
            }
            case "ASSIGN", "REPLACE" -> {
                required.addAll(Set.of("zoneCode", "sensorId", "newStreamId", "newExpectedVersion",
                        "expectedCurrentAssignmentId", "expectedCurrentState", "expectedUnit",
                        "expectedExternalSensorId", "mqttTopic", "reactivatePolling"));
                optional.addAll(Set.of("mappingId", "expectedMappingVersion", "bindIfUnbound"));
                if (kind.equals("REPLACE")) {
                    required.addAll(Set.of("oldStreamId", "oldAssignmentId", "oldExpectedVersion"));
                }
            }
            case "DISABLE" ->
                required.addAll(Set.of("zoneCode", "sensorId", "oldStreamId", "oldAssignmentId", "oldExpectedVersion"));
            default -> throw ZoneSourceFailure.invalid("kind");
        }
        for (String key : root.propertyNames()) {
            if (!required.contains(key) && !optional.contains(key)) {
                throw ZoneSourceFailure.invalid(key);
            }
        }
        for (String key : required) {
            if (!root.has(key)) {
                throw ZoneSourceFailure.invalid(key);
            }
        }
        var body = new TreeMap<String, Object>();
        body.put("contractVersion", version);
        body.put("kind", kind);
        for (String key : root.propertyNames()) {
            if (Set.of("operationId", "kind", "contractVersion").contains(key)) {
                continue;
            }
            var node = root.get(key);
            if (Set.of("reactivatePolling", "bindIfUnbound").contains(key)) {
                if (!node.isBoolean()) {
                    throw ZoneSourceFailure.invalid(key);
                }
                body.put(key, node.booleanValue());
                continue;
            }
            String value = string(root, key, Set.of("displayName", "nodeId", "expectedCurrentAssignmentId",
                    "expectedUnit", "expectedExternalSensorId", "mqttTopic").contains(key));
            if (value != null) {
                int max = switch (key) {
                    case "reason", "mqttTopic" -> key.equals("reason") ? 1000 : 1024;
                    case "displayName" -> 200;
                    case "expectedUnit" -> 64;
                    default -> 255;
                };
                text(value, key, max, !key.equals("displayName"));
                if (key.endsWith("Id") && !key.equals("externalId") && !key.equals("expectedExternalSensorId")) {
                    id(value, key, false);
                }
                if (key.endsWith("Version")) {
                    id(value, key, true);
                }
            }
            body.put(key, value);
        }
        if (kind.equals("REGISTER_NODE") && !Set.of("STATION", "DEVICE").contains(body.get("nodeKind"))) {
            throw ZoneSourceFailure.invalid("nodeKind");
        }
        if (kind.equals("REGISTER_NODE")) {
            body.putIfAbsent("displayName", null);
        }
        if (kind.equals("REGISTER_STREAM")) {
            if (body.containsKey("dataBasis") && !Set.of("SYNTHETIC_TEST", "UNVERIFIED_TELEMETRY")
                    .contains(body.get("dataBasis"))) {
                throw ZoneSourceFailure.invalid("dataBasis");
            }
            boolean node = body.get("nodeId") != null, topic = body.get("mqttTopic") != null;
            if (node == topic) {
                throw ZoneSourceFailure.invalid("nodeId");
            }
            body.putIfAbsent("nodeId", null);
            body.putIfAbsent("mqttTopic", null);
            try {
                SensorType.valueOf((String) body.get("sensorType"));
            } catch (RuntimeException e) {
                throw ZoneSourceFailure.invalid("sensorType");
            }
        }
        if (body.containsKey("expectedCurrentState")
                && !Set.of("OPEN", "NONE", "CLOSED").contains(body.get("expectedCurrentState"))) {
            throw ZoneSourceFailure.invalid("expectedCurrentState");
        }
        return new Command(operation, kind, Collections.unmodifiableSortedMap(body));
    }
    static String string(JsonNode root, String key, boolean nullable) {
        var n = root.get(key);
        if (n == null || n.isNull()) {
            if (nullable) {
                return null;
            }
            throw ZoneSourceFailure.invalid(key);
        }
        if (!n.isString()) {
            throw ZoneSourceFailure.invalid(key);
        }
        return n.asString();
    }
    static void text(String s, String field, int max, boolean controls) {
        if (s == null || (!field.equals("displayName") && s.isBlank()) || s.length() > max) {
            throw ZoneSourceFailure.invalid(field);
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == 0 || controls && Character.isISOControl(c)) {
                throw ZoneSourceFailure.invalid(field);
            }
            if (Character.isHighSurrogate(c)) {
                if (i + 1 >= s.length() || !Character.isLowSurrogate(s.charAt(++i))) {
                    throw ZoneSourceFailure.invalid(field);
                }
            } else if (Character.isLowSurrogate(c)) {
                throw ZoneSourceFailure.invalid(field);
            }
        }
    }
    static long id(String s, String field, boolean zero) {
        try {
            if (s == null || !s.matches(zero ? "0|[1-9][0-9]{0,18}" : "[1-9][0-9]{0,18}")) {
                throw ZoneSourceFailure.invalid(field);
            }
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            throw ZoneSourceFailure.invalid(field);
        }
    }
    public static UUID operation(String s) {
        if (s == null || !s.matches("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")) {
            throw ZoneSourceFailure.invalid("operationId");
        }
        return UUID.fromString(s);
    }
    static String canonical(SortedMap<String, Object> body) {
        var b = new StringBuilder("{");
        boolean first = true;
        for (var e : body.entrySet()) {
            if (!first) {
                b.append(',');
            }
            first = false;
            quote(b, e.getKey());
            b.append(':');
            Object v = e.getValue();
            if (v == null) {
                b.append("null");
            } else if (v instanceof Boolean) {
                b.append(v);
            } else {
                quote(b, (String) v);
            }
        }
        return b.append('}').toString();
    }
    static void quote(StringBuilder b, String s) {
        b.append('"');
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') {
                b.append('\\').append(c);
            } else if (c < 32) {
                b.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
            } else {
                b.append(c);
            }
        }
        b.append('"');
    }
    static String hash(String value) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
    static long lock(long actor, UUID operation) {
        return Long.parseUnsignedLong(hash("ZONE-SOURCE-002\n" + actor + "\n" + operation).substring(0, 16), 16);
    }
    public static JsonNode readTree(String value) {
        return JSON.readTree(value);
    }
    public static JsonNode readTree(byte[] value) {
        return JSON.readTree(value);
    }
}
