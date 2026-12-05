package ctu.project.duricare.farm.layout.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import ctu.project.duricare.farm.layout.exception.FarmVisualFailure;

/** Pure layout validation and canonical identity. No persistence or acquisition. */
public final class FarmVisualLayoutRules {
    public static final int EXTENT = 10000;
    public static final int MAX_ZONES = 200;
    public static final int MAX_BODY_BYTES = 65536;
    private static final Pattern HASH = Pattern.compile("[0-9a-f]{64}");
    private static final Pattern UUID_TEXT = Pattern
            .compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    private FarmVisualLayoutRules() {
    }

    public record Placement(long zoneId, int x, int y, int width, int height, int zIndex) {
        public Placement {
            if (zoneId <= 0 || x < 0 || x >= EXTENT || y < 0 || y >= EXTENT || width < 1 || width > EXTENT || height < 1
                    || height > EXTENT || x + width > EXTENT || y + height > EXTENT || zIndex < 0
                    || zIndex >= MAX_ZONES) {
                throw FarmVisualFailure.invalid("FV_GEOMETRY_INVALID");
            }
        }
    }

    public record Save(UUID operationId, String expectedVersion, String expectedZoneCatalogHash,
            List<Placement> items) {
        public Save {
            if (operationId == null || items == null || items.size() > MAX_ZONES) {
                throw FarmVisualFailure.invalid("FV_REQUEST_INVALID");
            }
            FarmVisualVersion.parse(expectedVersion);
            if (expectedZoneCatalogHash == null || !HASH.matcher(expectedZoneCatalogHash).matches()) {
                throw FarmVisualFailure.invalid("FV_CATALOG_HASH_INVALID");
            }
            var ids = new HashSet<Long>();
            for (var item : items) {
                if (item == null) {
                    throw FarmVisualFailure.invalid("FV_REQUEST_INVALID");
                }
                if (!ids.add(item.zoneId())) {
                    throw FarmVisualFailure.invalid("FV_ZONE_DUPLICATE");
                }
            }
            var canonical = new ArrayList<>(items);
            canonical.sort(Comparator.comparingLong(Placement::zoneId));
            items = List.copyOf(canonical);
        }
    }

    public static UUID operationId(String text) {
        if (text == null || !UUID_TEXT.matcher(text).matches()) {
            throw FarmVisualFailure.invalid("FV_REQUEST_INVALID");
        }
        return UUID.fromString(text);
    }

    public static String catalogHash(long farmId, Map<Long, String> codes) {
        positive(farmId);
        if (codes == null) {
            throw FarmVisualFailure.invalid("FV_REQUEST_INVALID");
        }
        if (codes.size() > MAX_ZONES) {
            throw new FarmVisualFailure(422, "FV_FARM_ZONE_LIMIT");
        }
        var text = new StringBuilder("FVC1\n").append(farmId).append('\n');
        codes.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            positive(entry.getKey());
            String code = entry.getValue();
            if (code == null || code.codePoints().anyMatch(
                    c -> Character.isISOControl(c) || c == 0x2028 || c == 0x2029 || c >= 0xD800 && c <= 0xDFFF)) {
                throw new FarmVisualFailure(503, "FV_ZONE_CATALOG_UNSUPPORTED");
            }
            text.append(entry.getKey()).append(':').append(code).append('\n');
        });
        return hash(text.toString());
    }

    public static String canonicalRequest(long farmId, long actorId, Save request) {
        positive(farmId);
        positive(actorId);
        if (request == null) {
            throw FarmVisualFailure.invalid("FV_REQUEST_INVALID");
        }
        var text = new StringBuilder("FVR1\n").append(farmId).append('\n').append(actorId).append('\n')
                .append(request.expectedVersion()).append('\n').append(request.expectedZoneCatalogHash()).append('\n');
        for (var p : request.items()) {
            text.append(p.zoneId()).append(',').append(p.x()).append(',').append(p.y()).append(',').append(p.width())
                    .append(',').append(p.height()).append(',').append(p.zIndex()).append('\n');
        }
        return text.toString();
    }

    public static String requestHash(long farmId, long actorId, Save request) {
        return hash(canonicalRequest(farmId, actorId, request));
    }

    public static String hash(String value) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable");
        }
    }

    private static void positive(Long id) {
        if (id == null || id <= 0) {
            throw FarmVisualFailure.invalid("FV_REQUEST_INVALID");
        }
    }
}
