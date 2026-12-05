package ctu.project.duricare.telemetry.iotlab.sample.service;

import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.UUID;

import tools.jackson.core.StreamReadConstraints;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.telemetry.iotlab.sample.exception.SampleFailure;

/** ITS-1: strict UTF-8, string-only bounded fields and exact, sorted canonical bytes. */
public final class SampleCodec {
    static final JsonMapper JSON = JsonMapper
            .builder(JsonFactory.builder()
                    .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(8).maxStringLength(5_000_000)
                            .maxNumberLength(20).build())
                    .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build())
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    static final Set<String> FIELDS = Set.of("contractVersion", "kind", "operationId", "mappingId",
            "expectedMappingVersion", "sourceStreamId", "assignmentId", "expectedAssignmentVersion", "sensorId",
            "zoneCode", "from", "to", "reason");
    private SampleCodec() {
    }
    public static String json(Object value) {
        return JSON.writeValueAsString(value);
    }
    public static <T> T readJson(String value, Class<T> type) {
        return JSON.readValue(value, type);
    }
    public record Command(UUID operationId, SortedMap<String, String> body) {
        public String text(String key) {
            return body.get(key);
        }
        public long id(String key) {
            return Long.parseLong(text(key));
        }
        public Instant from() {
            return Instant.parse(text("from"));
        }
        public Instant to() {
            return Instant.parse(text("to"));
        }
        public String canonical() {
            return JSON.writeValueAsString(body);
        }
        public String hash() {
            return sha(canonical());
        }
    }
    public static Command parse(byte[] raw) {
        if (raw == null) {
            throw SampleFailure.invalid();
        }
        if (raw.length > 4096) {
            throw new SampleFailure(413, "ITS_BODY_TOO_LARGE");
        }
        JsonNode n;
        try {
            n = JSON.readTree(StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(raw)).toString());
        } catch (Exception e) {
            throw SampleFailure.invalid();
        }
        if (n == null || !n.isObject() || n.size() != FIELDS.size()) {
            throw SampleFailure.invalid();
        }
        var b = new TreeMap<String, String>();
        for (String k : n.propertyNames()) {
            if (!FIELDS.contains(k) || !n.get(k).isString()) {
                throw SampleFailure.invalid();
            }
            String s = n.get(k).asString();
            text(s, k.equals("reason") ? 500 : 255);
            b.put(k, s);
        }
        if (!"ITS-1".equals(b.get("contractVersion")) || !"CAPTURE_SAMPLE".equals(b.get("kind"))) {
            throw SampleFailure.invalid();
        }
        UUID op = operation(b.remove("operationId"));
        for (String k : List.of("mappingId", "expectedMappingVersion", "sourceStreamId", "assignmentId",
                "expectedAssignmentVersion", "sensorId")) {
            decimal(b.get(k), k.equals("expectedMappingVersion"));
        }
        Instant from = time(b.get("from")), to = time(b.get("to"));
        if (!from.isBefore(to) || Duration.between(from, to).compareTo(Duration.ofHours(24)) > 0) {
            throw new SampleFailure(400, "ITS_WINDOW_INVALID");
        }
        return new Command(op, Collections.unmodifiableSortedMap(b));
    }
    public static void text(String s, int max) {
        if (s == null || s.isBlank() || !s.equals(s.strip()) || s.length() > max) {
            throw SampleFailure.invalid();
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isISOControl(c)) {
                throw SampleFailure.invalid();
            }
            if (Character.isHighSurrogate(c)) {
                if (++i >= s.length() || !Character.isLowSurrogate(s.charAt(i))) {
                    throw SampleFailure.invalid();
                }
            } else if (Character.isLowSurrogate(c)) {
                throw SampleFailure.invalid();
            }
        }
    }
    static long decimal(String s, boolean zero) {
        try {
            if (s == null || !s.matches(zero ? "0|[1-9][0-9]{0,18}" : "[1-9][0-9]{0,18}")) {
                throw SampleFailure.invalid();
            }
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            throw SampleFailure.invalid();
        }
    }
    public static UUID operation(String s) {
        if (s == null || !s.matches("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")) {
            throw SampleFailure.invalid();
        }
        return UUID.fromString(s);
    }
    static Instant time(String s) {
        try {
            if (s == null || !s.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}\\.[0-9]{3}Z")) {
                throw SampleFailure.invalid();
            }
            var t = Instant.parse(s);
            if (!DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC).format(t)
                    .equals(s)) {
                throw SampleFailure.invalid();
            }
            return t;
        } catch (RuntimeException e) {
            throw new SampleFailure(400, "ITS_WINDOW_INVALID");
        }
    }
    public static String sha(String s) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
    public static JsonNode readTree(String value) {
        return JSON.readTree(value);
    }
    public static JsonNode readTree(byte[] value) {
        return JSON.readTree(value);
    }
}
