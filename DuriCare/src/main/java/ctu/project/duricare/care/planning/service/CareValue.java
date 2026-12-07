package ctu.project.duricare.care.planning.service;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.UUID;

import tools.jackson.databind.JsonNode;

import ctu.project.duricare.care.planning.exception.CarePlanFailure;

public final class CareValue {
    private CareValue() {
    }

    public static String text(JsonNode node, String key, int max) {
        JsonNode value = node.get(key);
        if (value == null || !value.isString()) {
            throw CarePlanFailure.invalid(key);
        }
        return text(value.asString(), key, max);
    }

    public static String text(String value, String key, int max) {
        if (value == null || value.isBlank() || value.length() > max || !value.equals(value.strip())
                || !Normalizer.isNormalized(value, Normalizer.Form.NFC)) {
            throw CarePlanFailure.invalid(key);
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isISOControl(c) || Character.isLowSurrogate(c)) {
                throw CarePlanFailure.invalid(key);
            }
            if (Character.isHighSurrogate(c) && (++i == value.length() || !Character.isLowSurrogate(value.charAt(i)))) {
                throw CarePlanFailure.invalid(key);
            }
        }
        return value;
    }

    public static long version(JsonNode node, String key, boolean zero) {
        return decimal(text(node, key, 19), key, zero);
    }

    public static long decimal(String value, String key, boolean zero) {
        if (value == null || !value.matches(zero ? "0|[1-9][0-9]{0,18}" : "[1-9][0-9]{0,18}")) {
            throw CarePlanFailure.invalid(key);
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException invalid) {
            throw CarePlanFailure.invalid(key);
        }
    }

    public static long next(long value) {
        if (value == Long.MAX_VALUE || value < 0) {
            throw new CarePlanFailure(409, "CCP_VERSION_EXHAUSTED");
        }
        return value + 1;
    }

    public static UUID uuid(String value) {
        try {
            UUID id = UUID.fromString(value);
            if (!id.toString().equals(value)) {
                throw new IllegalArgumentException();
            }
            return id;
        } catch (RuntimeException invalid) {
            throw CarePlanFailure.invalid("id");
        }
    }

    public static UUID uuid(JsonNode node, String key) {
        return uuid(text(node, key, 36));
    }

    public static BigDecimal amount(String value) {
        if (value == null || !value.matches("(0|[1-9][0-9]{0,12})(\\.[0-9]{1,8})?")) {
            throw CarePlanFailure.invalid("amount");
        }
        return new BigDecimal(value);
    }

    public static BigDecimal amount(JsonNode node, String key) {
        return amount(text(node, key, 22));
    }

    public static LocalDate date(JsonNode node, String key) {
        String value = text(node, key, 10);
        try {
            LocalDate date = LocalDate.parse(value);
            if (!date.toString().equals(value) || date.getYear() < 1900 || date.getYear() > 9999) {
                throw new IllegalArgumentException();
            }
            return date;
        } catch (RuntimeException invalid) {
            throw CarePlanFailure.invalid(key);
        }
    }

    public static boolean bool(JsonNode node, String key) {
        JsonNode value = node.get(key);
        if (value == null || !value.isBoolean()) {
            throw CarePlanFailure.invalid(key);
        }
        return value.booleanValue();
    }

    public static String plain(BigDecimal value) {
        return value.signum() == 0 ? "0" : value.stripTrailingZeros().toPlainString();
    }
}
