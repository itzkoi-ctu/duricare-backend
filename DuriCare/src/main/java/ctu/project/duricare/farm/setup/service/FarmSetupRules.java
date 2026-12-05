package ctu.project.duricare.farm.setup.service;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import ctu.project.duricare.farm.dto.FarmRequest;
import ctu.project.duricare.farm.setup.exception.FarmSetupFailure;

public final class FarmSetupRules {
    public static final String CONTRACT = "FARM-SETUP-001-v1";
    private FarmSetupRules() {
    }
    public static UUID operation(List<String> headers) {
        if (headers == null) {
            return null;
        }
        if (headers.size() != 1 || headers.get(0) == null
                || !headers.get(0).matches("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")) {
            throw new FarmSetupFailure(400, "FS_INVALID_OPERATION_ID");
        }
        return UUID.fromString(headers.get(0));
    }
    public static UUID operation(String value) {
        return operation(Collections.singletonList(value));
    }
    public static void positiveId(Long id) {
        if (id == null || id <= 0) {
            throw FarmSetupFailure.invalid("id", "POSITIVE_ID_REQUIRED");
        }
    }
    public static FarmRequest normalize(FarmRequest input) {
        if (input == null) {
            throw FarmSetupFailure.invalid("$request", "OBJECT_REQUIRED");
        }
        var errors = new ArrayList<FarmSetupFailure.FieldError>();
        text(input.name(), "name", errors);
        text(input.location(), "location", errors);
        if (!errors.isEmpty()) {
            throw new FarmSetupFailure(400, "FS_VALIDATION", errors);
        }
        String name = input.name() == null ? null : input.name().strip();
        String location = input.location() == null ? null : input.location().strip();
        if (name == null || name.isBlank() || name.length() > 255) {
            errors.add(FarmSetupFailure.field("name", "NAME_REQUIRED_MAX_255"));
        }
        if (location != null && location.length() > 255) {
            errors.add(FarmSetupFailure.field("location", "MAX_255"));
        }
        if (location != null && location.isEmpty()) {
            location = null;
        }
        Double area = input.area(), lat = input.latitude(), lon = input.longitude();
        if (area != null && (!Double.isFinite(area) || area <= 0)) {
            errors.add(FarmSetupFailure.field("area", "FINITE_POSITIVE_REQUIRED"));
        }
        if ((lat == null) != (lon == null)) {
            errors.add(FarmSetupFailure.field(lat == null ? "latitude" : "longitude", "COORDINATE_PAIR_REQUIRED"));
        }
        if (lat != null && (!Double.isFinite(lat) || lat < -90 || lat > 90)) {
            errors.add(FarmSetupFailure.field("latitude", "LATITUDE_RANGE"));
        }
        if (lon != null && (!Double.isFinite(lon) || lon < -180 || lon > 180)) {
            errors.add(FarmSetupFailure.field("longitude", "LONGITUDE_RANGE"));
        }
        if (!errors.isEmpty()) {
            throw new FarmSetupFailure(400, "FS_VALIDATION", errors);
        }
        return new FarmRequest(name, location, area, zero(lat), zero(lon));
    }
    private static Double zero(Double value) {
        if (value == null) {
            return null;
        }
        if (value == 0) {
            return Double.valueOf(0.0);
        }
        return value;
    }
    static void text(String value, String field, List<FarmSetupFailure.FieldError> errors) {
        if (value == null) {
            return;
        }
        if (value.indexOf('\0') >= 0) {
            errors.add(FarmSetupFailure.field(field, "TEXT_NUL"));
            return;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (++i == value.length() || !Character.isLowSurrogate(value.charAt(i))) {
                    errors.add(FarmSetupFailure.field(field, "TEXT_UNICODE"));
                    return;
                }
            } else if (Character.isLowSurrogate(c)) {
                errors.add(FarmSetupFailure.field(field, "TEXT_UNICODE"));
                return;
            }
        }
    }
    /** Exact C0 JSON grammar, independent of map order, locale or Jackson defaults. */
    static String quote(String value) {
        if (value == null) {
            return "null";
        }
        var errors = new ArrayList<FarmSetupFailure.FieldError>();
        text(value, "$request", errors);
        if (!errors.isEmpty()) {
            throw new FarmSetupFailure(400, "FS_VALIDATION", errors);
        }
        var out = new StringBuilder("\"");
        for (char c : value.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\t' -> out.append("\\t");
                case '\n' -> out.append("\\n");
                case '\f' -> out.append("\\f");
                case '\r' -> out.append("\\r");
                default -> {
                    if (c < 32) {
                        out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }
    public static String farmCanonical(long actor, FarmRequest request) {
        var r = normalize(request);
        return prefix(actor, "FARM_CREATE") + "{\"name\":" + quote(r.name()) + ",\"location\":" + quote(r.location())
                + ",\"area\":" + r.area() + ",\"latitude\":" + r.latitude() + ",\"longitude\":" + r.longitude() + "}}";
    }
    public static String ownerCanonical(long actor, String normalizedEmail, long farm) {
        return prefix(actor, "OWNER_CREATE") + "{\"email\":" + quote(normalizedEmail) + ",\"farmId\":" + farm + "}}";
    }
    private static String prefix(long actor, String kind) {
        return "{\"contractVersion\":\"" + CONTRACT + "\",\"actorId\":" + actor + ",\"kind\":\"" + kind
                + "\",\"payload\":";
    }
    public static byte[] digest(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
    public static String hash(String value) {
        return HexFormat.of().formatHex(digest(value));
    }
    public static long lock(long actor, UUID operation) {
        return ByteBuffer.wrap(digest(CONTRACT + ":" + actor + ":" + operation)).getLong();
    }
}
