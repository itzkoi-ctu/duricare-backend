package ctu.project.duricare.care.planning.service;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;

import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.care.planning.dto.CareCommand;
import ctu.project.duricare.care.planning.exception.CarePlanFailure;

/** CCP-CANON-1 is deliberately shared by request receipts and immutable draft hashes. */
public final class CareCommandCodec {
    public static final int MAX_REQUEST_BYTES = 262144;
    public static final JsonMapper JSON = JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    private static final Map<String, Set<String>> KEYS = Map.ofEntries(
            Map.entry("ADOPT_AI_PROPOSAL",
                    Set.of("proposalId", "expectedProposalVersion", "resultHash", "contextHash", "expectedCycleVersion",
                            "planId", "expectedPlanVersion")),
            Map.entry("SET_PROFILE",
                    Set.of("expectedVersion", "treeCount", "variety", "plantingDate", "growthStage",
                            "homogeneousConfirmed", "evidenceRefs")),
            Map.entry("RECONCILE_CYCLE",
                    Set.of("expectedCycleVersion", "profileRevisionId", "startDate", "endDate", "effectiveApplications",
                            "knownNoApplications", "reviewedHistoryEpoch")),
            Map.entry("SAVE_DRAFT",
                    Set.of("planId", "expectedPlanVersion", "expectedCycleVersion", "profileRevisionId",
                            "ruleRevisionId", "title", "windowStart", "windowEnd", "proposedTasks")),
            Map.entry("ACTIVATE_PLAN",
                    Set.of("planId", "expectedPlanVersion", "expectedCycleVersion", "draftHash", "reviewed")),
            Map.entry("SUPERSEDE_PLAN",
                    Set.of("oldPlanId", "newDraftPlanId", "expectedOldVersion", "expectedNewVersion",
                            "expectedCycleVersion", "draftHash", "reviewed")),
            Map.entry("CANCEL_PLAN", Set.of("planId", "expectedPlanVersion", "expectedCycleVersion", "reason")),
            Map.entry("RESCHEDULE_TASK",
                    Set.of("taskId", "expectedTaskVersion", "expectedCycleVersion", "newScheduledDate", "reason")),
            Map.entry("SKIP_TASK", Set.of("taskId", "expectedTaskVersion", "expectedCycleVersion", "reason")),
            Map.entry("COMPLETE_TASK",
                    Set.of("taskId", "expectedTaskVersion", "expectedCycleVersion", "performedAt", "actualTreeCount",
                            "actualProducts", "note")),
            Map.entry("CORRECT_EXECUTION",
                    Set.of("executionId", "expectedCycleVersion", "performedAt", "actualTreeCount", "actualProducts",
                            "note", "reason")),
            Map.entry("SET_REMINDER_PREFERENCE", Set.of("expectedVersion", "careReminders")));

    private CareCommandCodec() {
    }

    public static CareCommand parse(byte[] raw) {
        if (raw == null || raw.length == 0 || raw.length > MAX_REQUEST_BYTES) {
            throw CarePlanFailure.invalid("request");
        }
        JsonNode root;
        try {
            var decoder = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            root = JSON.readTree(decoder.decode(ByteBuffer.wrap(raw)).toString());
        } catch (RuntimeException | CharacterCodingException invalid) {
            throw CarePlanFailure.invalid("request");
        }
        exact(root, Set.of("protocol", "operationId", "farmId", "zoneId", "kind", "payload"));
        if (!"CCP-1".equals(CareValue.text(root, "protocol", 5))) {
            throw CarePlanFailure.invalid("protocol");
        }
        String kind = CareValue.text(root, "kind", 32);
        Set<String> keys = KEYS.get(kind);
        if (keys == null) {
            throw CarePlanFailure.invalid("kind");
        }
        exact(root.get("payload"), keys);
        validateScalars(root, 0);
        String canonical = "CCP-CANON-1\n" + canonical(root);
        if (canonical.getBytes(StandardCharsets.UTF_8).length > MAX_REQUEST_BYTES) {
            throw CarePlanFailure.invalid("request");
        }
        return new CareCommand(CareValue.uuid(root, "operationId"), CareValue.version(root, "farmId", false),
                CareValue.version(root, "zoneId", false), kind, root.get("payload").deepCopy(), canonical,
                hash(canonical));
    }

    public static void exact(JsonNode node, Set<String> keys) {
        if (node == null || !node.isObject() || node.size() != keys.size()) {
            throw CarePlanFailure.invalid("fields");
        }
        for (String key : node.propertyNames()) {
            if (!keys.contains(key)) {
                throw CarePlanFailure.invalid(key);
            }
        }
    }

    private static void validateScalars(JsonNode node, int depth) {
        if (depth > 24) {
            throw CarePlanFailure.invalid("depth");
        }
        if (node.isObject()) {
            for (String key : node.propertyNames()) {
                CareValue.text(key, "key", 160);
                validateScalars(node.get(key), depth + 1);
            }
        } else if (node.isArray()) {
            if (node.size() > 100) {
                throw CarePlanFailure.invalid("array");
            }
            for (JsonNode value : node) {
                validateScalars(value, depth + 1);
            }
        } else if (node.isString()) {
            CareValue.text(node.asString(), "text", 2000);
        } else if (!node.isBoolean() && !node.isNull()) {
            throw CarePlanFailure.invalid("decimalStringRequired");
        }
    }

    public static String canonical(JsonNode node) {
        if (node.isObject()) {
            var keys = new ArrayList<String>(node.propertyNames());
            keys.sort((a, b) -> {
                int[] x = a.codePoints().toArray(), y = b.codePoints().toArray();
                for (int i = 0; i < Math.min(x.length, y.length); i++) {
                    if (x[i] != y[i]) {
                        return Integer.compare(x[i], y[i]);
                    }
                }
                return Integer.compare(x.length, y.length);
            });
            var fields = new ArrayList<String>();
            for (String key : keys) {
                fields.add(JSON.writeValueAsString(key) + ":" + canonical(node.get(key)));
            }
            return "{" + String.join(",", fields) + "}";
        }
        if (node.isArray()) {
            var values = new ArrayList<String>();
            for (JsonNode value : node) {
                values.add(canonical(value));
            }
            return "[" + String.join(",", values) + "]";
        }
        return JSON.writeValueAsString(node);
    }

    public static String hash(String text) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
