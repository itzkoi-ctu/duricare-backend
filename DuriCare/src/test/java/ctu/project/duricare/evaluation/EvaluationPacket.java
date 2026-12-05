package ctu.project.duricare.evaluation;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;

/** Versioned local manifest validation, independent of Spring/runtime credentials. */
public final class EvaluationPacket {
    public static final JsonMapper JSON = JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    public static final String BASE = "bacbff3d09136f4a0ee600a8ac23d0989ff9601b";
    public record Packet(Path root, JsonNode corpus, JsonNode questions, JsonNode splits, JsonNode gold,
            JsonNode protocol, Map<String, String> hashes) {
    }
    private EvaluationPacket() {
    }

    public static Packet read(Path root) throws Exception {
        root = root.toAbsolutePath().normalize();
        check(!root.toString().startsWith("\\\\") && !root.toString().startsWith("//"), "NETWORK_PACKET_FORBIDDEN");
        check(Files.isDirectory(root) && !Files.isSymbolicLink(root), "LOCAL_PACKET_REQUIRED");
        var freeze = readFile(root, "freeze.json");
        keys(freeze, "format", "files");
        eq(freeze, "format", "DURI-EVAL-FREEZE-1");
        var names = List.of("corpus.json", "questions.json", "splits.json", "gold.json", "protocol.json");
        keys(freeze.get("files"), names.toArray(String[]::new));
        var values = new LinkedHashMap<String, JsonNode>();
        var hashes = new LinkedHashMap<String, String>();
        for (String name : names) {
            String expected = text(freeze.get("files"), name);
            check(expected.matches("[a-f0-9]{64}"), "HASH_REQUIRED");
            byte[] bytes = readBytes(root, name);
            String actual = hash(bytes);
            check(actual.equals(expected), "FROZEN_INPUT_DRIFT:" + name);
            hashes.put(name, actual);
            values.put(name, JSON.readTree(bytes));
        }
        var packet = new Packet(root, values.get(names.get(0)), values.get(names.get(1)), values.get(names.get(2)),
                values.get(names.get(3)), values.get(names.get(4)), Map.copyOf(hashes));
        validate(packet);
        return packet;
    }

    static JsonNode readFile(Path root, String name) throws Exception {
        return JSON.readTree(readBytes(root, name));
    }

    static byte[] readBytes(Path root, String name) throws Exception {
        Path file = root.resolve(name);
        check(Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) && !Files.isSymbolicLink(file)
                && file.toRealPath().getParent().equals(root.toRealPath()), "LOCAL_FILE_REQUIRED");
        check(Files.size(file) <= 4_194_304, "MANIFEST_TOO_LARGE");
        byte[] bytes = Files.readAllBytes(file);
        check(bytes.length <= 4_194_304, "MANIFEST_TOO_LARGE");
        return bytes;
    }

    public static void validate(Packet p) {
        var corpus = p.corpus();
        keys(corpus, "format", "classification", "license", "disclosure", "model", "chunks");
        eq(corpus, "format", "DURI-EVAL-CORPUS-1");
        // This execution package has no approved curated vectors. Never accept a
        // real corpus by re-labelling cached hashes as vectors or synthetic gold.
        eq(corpus, "classification", "SYNTHETIC_FUNCTIONAL");
        text(corpus, "license");
        text(corpus, "disclosure");
        var model = corpus.get("model");
        keys(model, "id", "revision", "dimension", "distance", "provenance", "fingerprint");
        eq(model, "id", "TEST-synthetic");
        eq(model, "revision", "TEST-fixed-1");
        eq(model, "distance", "COSINE");
        eq(model, "provenance", "DETERMINISTIC_SYNTHETIC_NOT_PROVIDER");
        int dimension = integer(model, "dimension", 3, 3);
        check(hash((text(model, "id") + "\n" + text(model, "revision") + "\n" + dimension + "\nCOSINE")
                .getBytes(StandardCharsets.UTF_8)).equals(text(model, "fingerprint")), "MODEL_FINGERPRINT_MISMATCH");
        var chunks = array(corpus, "chunks", 256);
        check(!chunks.isEmpty(), "EMPTY_CORPUS");
        var ids = new HashSet<String>();
        var identities = new HashSet<String>();
        for (var c : chunks) {
            keys(c, "id", "sourceId", "revisionId", "chunkId", "locator", "content", "contentHash", "title",
                    "classification", "license", "disclosure", "topic", "stage", "tier", "origin", "state", "vector",
                    "vectorHash", "modelFingerprint");
            check(ids.add(text(c, "id")), "DUPLICATE_CHUNK_ID");
            for (String key : List.of("sourceId", "revisionId", "chunkId")) {
                uuid(c, key);
            }
            check(identities.add(text(c, "sourceId") + ":" + text(c, "revisionId") + ":" + text(c, "chunkId")),
                    "DUPLICATE_IDENTITY");
            text(c, "locator");
            text(c, "title");
            text(c, "license");
            text(c, "disclosure");
            eq(c, "classification", "SYNTHETIC");
            check(text(c, "content").startsWith("TEST "), "SYNTHETIC_TEXT_MARKER");
            check(hash(text(c, "content").getBytes(StandardCharsets.UTF_8)).equals(text(c, "contentHash")),
                    "CONTENT_HASH_MISMATCH");
            enumValue(KnowledgeEntry.Topic.class, text(c, "topic"));
            if (!c.get("stage").isNull()) {
                enumValue(GrowthStage.class, text(c, "stage"));
            }
            enumValue(KnowledgeEntry.Tier.class, text(c, "tier"));
            oneOf(text(c, "origin"), "LEGACY", "GOVERNED");
            oneOf(text(c, "state"), "ACTIVE", "PENDING", "REVOKED", "SUPERSEDED", "STALE", "MALFORMED");
            check(!text(c, "origin").equals("LEGACY") || text(c, "state").equals("ACTIVE"),
                    "LEGACY_HAS_NO_GOVERNED_LIFECYCLE");
            check(text(c, "modelFingerprint").equals(text(model, "fingerprint")), "MODEL_SOURCE_INCOMPATIBLE");
            vector(c, dimension);
        }
        keys(p.questions(), "format", "items");
        eq(p.questions(), "format", "DURI-EVAL-QUESTIONS-1");
        var questions = array(p.questions(), "items", 128);
        check(!questions.isEmpty(), "EMPTY_QUESTIONS");
        var qids = new HashSet<String>();
        for (var q : questions) {
            keys(q, "id", "question", "family", "sourceIds", "revisionIds", "topic", "stage", "scope", "answerability",
                    "conflict", "labelStatus", "vector", "vectorHash");
            check(qids.add(text(q, "id")), "DUPLICATE_QUESTION");
            text(q, "family");
            check(text(q, "question").startsWith("TEST "), "SYNTHETIC_QUESTION_MARKER");
            eq(q, "labelStatus", "UNLABELED");
            oneOf(text(q, "answerability"), "UNKNOWN", "NO_ANSWER_FIXTURE", "ANSWERABLE_FIXTURE");
            oneOf(text(q, "conflict"), "NONE", "CONFLICT_FIXTURE", "UNKNOWN");
            if (!q.get("topic").isNull()) {
                enumValue(KnowledgeEntry.Topic.class, text(q, "topic"));
            }
            if (!q.get("stage").isNull()) {
                enumValue(GrowthStage.class, text(q, "stage"));
            }
            for (String key : List.of("sourceIds", "revisionIds")) {
                var declared = array(q, key, 256);
                check(!declared.isEmpty(), "QUESTION_GROUPS_REQUIRED");
                for (var id : declared) {
                    check(id.isTextual(), "INVALID_GROUP");
                    check(chunks.stream().anyMatch(
                            c -> text(c, key.equals("sourceIds") ? "sourceId" : "revisionId").equals(id.asText())),
                            "UNKNOWN_GROUP");
                }
            }
            var sourceIds = array(q, "sourceIds", 256).stream().map(JsonNode::asText).toList();
            for (var id : array(q, "revisionIds", 256)) {
                check(chunks.stream().anyMatch(
                        c -> text(c, "revisionId").equals(id.asText()) && sourceIds.contains(text(c, "sourceId"))),
                        "SOURCE_REVISION_BINDING_MISMATCH");
            }
            keys(q.get("scope"), "role", "farmId", "zoneCode");
            eq(q.get("scope"), "role", "ADMIN_OFFLINE_GLOBAL");
            check(q.get("scope").get("farmId").isNull() && q.get("scope").get("zoneCode").isNull(),
                    "SCOPED_CORPUS_UNSUPPORTED");
            vector(q, dimension);
        }
        validateSplits(p.splits(), questions);
        for (var c : chunks) {
            var parts = new HashSet<String>();
            for (var q : questions) {
                boolean source = array(q, "sourceIds", 256).stream()
                        .anyMatch(x -> x.asText().equals(text(c, "sourceId")));
                boolean revision = array(q, "revisionIds", 256).stream()
                        .anyMatch(x -> x.asText().equals(text(c, "revisionId")));
                if (source || revision) {
                    parts.add(text(p.splits().get("assignments"), text(q, "id")));
                }
            }
            check(parts.size() == 1, "CORPUS_SPLIT_COVERAGE_OR_LEAKAGE");
        }
        keys(p.gold(), "format", "status", "reviews", "approvalReference");
        eq(p.gold(), "format", "DURI-EVAL-GOLD-1");
        eq(p.gold(), "status", "UNLABELED");
        check(array(p.gold(), "reviews", 128).isEmpty(), "NO_EXPERT_GOLD_GRANTED");
        check(p.gold().get("approvalReference").isNull(), "NO_GOLD_APPROVAL_GRANTED");
        var protocol = p.protocol();
        keys(protocol, "format", "revision", "status", "approvalReference", "backendBase", "candidates", "returns",
                "similarityWeight", "tierWeight", "tierWeights", "minFinalScore", "k", "maxCalls", "maxPoints",
                "labelPolicy", "timing");
        eq(protocol, "format", "DURI-EVAL-PROTOCOL-1");
        eq(protocol, "status", "PROPOSED");
        text(protocol, "revision");
        check(protocol.get("approvalReference").isNull(), "NO_QUALITY_PROTOCOL_GRANTED");
        eq(protocol, "backendBase", BASE);
        integer(protocol, "candidates", 8, 8);
        integer(protocol, "returns", 3, 3);
        integer(protocol, "maxCalls", 4, 4);
        integer(protocol, "maxPoints", 64, 64);
        numberEq(protocol, "similarityWeight", .7);
        numberEq(protocol, "tierWeight", .3);
        numberEq(protocol, "minFinalScore", 0);
        var weights = protocol.get("tierWeights");
        keys(weights, "A", "B", "C", "D", "E", "UNKNOWN");
        Map.of("A", 1., "B", .9, "C", .85, "D", .5, "E", .6, "UNKNOWN", .5)
                .forEach((key, value) -> numberEq(weights, key, value));
        integer(protocol, "k", 1, 3);
        eq(protocol, "labelPolicy", "UNLABELED_NO_QUALITY_SCORES");
        eq(protocol, "timing", "NOT_MEASURED");
    }

    static void validateSplits(JsonNode split, List<JsonNode> questions) {
        keys(split, "format", "status", "assignments");
        eq(split, "format", "DURI-EVAL-SPLIT-1");
        eq(split, "status", "FROZEN_SYNTHETIC_NO_TUNING");
        var assignments = split.get("assignments");
        check(assignments.isObject(), "INVALID_ASSIGNMENTS");
        var keys = new HashSet<String>();
        assignments.propertyNames().forEach(keys::add);
        check(keys.equals(new HashSet<>(questions.stream().map(q -> text(q, "id")).toList())),
                "SPLIT_COVERAGE_MISMATCH");
        var groups = new HashMap<String, String>();
        for (var q : questions) {
            String part = text(assignments, text(q, "id"));
            oneOf(part, "TRAINING", "CALIBRATION", "HELD_OUT");
            var related = new ArrayList<String>();
            related.add("F:" + text(q, "family"));
            array(q, "sourceIds", 256).forEach(n -> related.add("S:" + n.asText()));
            array(q, "revisionIds", 256).forEach(n -> related.add("R:" + n.asText()));
            for (String group : related) {
                check(part.equals(groups.computeIfAbsent(group, k -> part)), "SPLIT_LEAKAGE");
            }
        }
    }

    static void vector(JsonNode n, int dimension) {
        var values = array(n, "vector", 64);
        check(values.size() == dimension, "VECTOR_DIMENSION_MISMATCH");
        double norm = 0;
        for (var v : values) {
            check(v.isNumber() && Double.isFinite(v.doubleValue()) && Float.isFinite((float) v.doubleValue()),
                    "NONFINITE_VECTOR");
            norm += v.doubleValue() * v.doubleValue();
        }
        check(norm > 0 && Double.isFinite(norm), "ZERO_OR_INVALID_VECTOR");
        check(hash(JSON.writeValueAsBytes(n.get("vector"))).equals(text(n, "vectorHash")), "VECTOR_HASH_MISMATCH");
    }
    static <E extends Enum<E>> void enumValue(Class<E> type, String value) {
        try {
            Enum.valueOf(type, value);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("INVALID_ENUM");
        }
    }
    static void uuid(JsonNode n, String k) {
        String s = text(n, k);
        check(UUID.fromString(s).toString().equals(s), "INVALID_UUID");
    }
    static void oneOf(String v, String... values) {
        check(Arrays.asList(values).contains(v), "INVALID_LITERAL");
    }
    static void eq(JsonNode n, String k, String v) {
        check(text(n, k).equals(v), "INVALID_" + k);
    }
    static void numberEq(JsonNode n, String k, double v) {
        check(n.get(k).isNumber() && Double.isFinite(n.get(k).doubleValue()) && n.get(k).doubleValue() == v,
                "PRODUCTION_CONFIG_DRIFT:" + k);
    }
    static String text(JsonNode n, String k) {
        var v = n == null ? null : n.get(k);
        check(v != null && v.isTextual() && !v.asText().isBlank() && v.asText().length() <= 8000,
                "STRING_REQUIRED:" + k);
        return v.asText();
    }
    static int integer(JsonNode n, String k, int lo, int hi) {
        var v = n.get(k);
        check(v != null && v.isIntegralNumber() && v.canConvertToInt() && v.intValue() >= lo && v.intValue() <= hi,
                "INTEGER_REQUIRED:" + k);
        return v.intValue();
    }
    static List<JsonNode> array(JsonNode n, String k, int max) {
        var v = n.get(k);
        check(v != null && v.isArray() && v.size() <= max, "ARRAY_REQUIRED:" + k);
        var a = new ArrayList<JsonNode>();
        v.forEach(a::add);
        return List.copyOf(a);
    }
    static void keys(JsonNode n, String... expected) {
        check(n != null && n.isObject(), "OBJECT_REQUIRED");
        var actual = new HashSet<String>();
        n.propertyNames().forEach(actual::add);
        check(actual.equals(Set.of(expected)), "UNKNOWN_OR_MISSING_FIELDS");
    }
    static void check(boolean ok, String message) {
        if (!ok) {
            throw new IllegalArgumentException(message);
        }
    }
    public static String hash(byte[] value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
