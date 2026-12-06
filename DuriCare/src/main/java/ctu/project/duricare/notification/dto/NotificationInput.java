package ctu.project.duricare.notification.dto;

import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Set;
import java.util.UUID;

import tools.jackson.core.StreamReadConstraints;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.notification.exception.NotificationFailure;

public final class NotificationInput {
    private static final JsonMapper JSON = JsonMapper
            .builder(JsonFactory.builder()
                    .streamReadConstraints(
                            StreamReadConstraints.builder().maxNestingDepth(16).maxStringLength(16384).build())
                    .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build())
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

    private NotificationInput() {
    }

    public static JsonNode object(byte[] raw, int maximum) {
        if (raw == null || raw.length > maximum) {
            throw NotificationFailure.invalid();
        }
        try {
            var utf8 = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            var result = JSON.readTree(utf8.decode(ByteBuffer.wrap(raw)).toString());
            if (result == null || !result.isObject()) {
                throw NotificationFailure.invalid();
            }
            return result;
        } catch (NotificationFailure invalid) {
            throw invalid;
        } catch (Exception invalid) {
            throw NotificationFailure.invalid();
        }
    }

    public static JsonNode exact(byte[] raw, String... fields) {
        var result = object(raw, 4096);
        if (!Set.copyOf(result.propertyNames()).equals(Set.of(fields))) {
            throw NotificationFailure.invalid();
        }
        return result;
    }

    public static long decimal(String value, boolean zero) {
        if (value == null || !value.matches(zero ? "0|[1-9][0-9]{0,18}" : "[1-9][0-9]{0,18}")) {
            throw NotificationFailure.invalid();
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException invalid) {
            throw NotificationFailure.invalid();
        }
    }

    public static long version(JsonNode value) {
        if (value == null || !value.isString()) {
            throw NotificationFailure.invalid();
        }
        return decimal(value.asString(), true);
    }

    public static boolean bool(JsonNode value) {
        if (value == null || !value.isBoolean()) {
            throw NotificationFailure.invalid();
        }
        return value.asBoolean();
    }

    public static UUID uuid(String value) {
        try {
            UUID id = UUID.fromString(value);
            if (!id.toString().equals(value)) {
                throw NotificationFailure.invalid();
            }
            return id;
        } catch (Exception invalid) {
            throw NotificationFailure.invalid();
        }
    }

    public record Callback(long generation, long zoneId, long version, int action) {
    }

    public static String callback(long generation, long zoneId, long version, int action) {
        if (generation < 0 || zoneId < 0 || version < 0 || action < 0 || action > 5) {
            throw NotificationFailure.invalid();
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(ByteBuffer.allocate(26).put((byte) 1)
                .putLong(generation).putLong(zoneId).putLong(version).put((byte) action).array());
    }

    public static Callback callback(String value) {
        try {
            byte[] bytes = Base64.getUrlDecoder().decode(value);
            if (bytes.length != 26) {
                throw NotificationFailure.invalid();
            }
            var buffer = ByteBuffer.wrap(bytes);
            if (buffer.get() != 1) {
                throw NotificationFailure.invalid();
            }
            var result = new Callback(buffer.getLong(), buffer.getLong(), buffer.getLong(), buffer.get());
            if (!callback(result.generation(), result.zoneId(), result.version(), result.action()).equals(value)) {
                throw NotificationFailure.invalid();
            }
            return result;
        } catch (Exception invalid) {
            throw NotificationFailure.invalid();
        }
    }
}
