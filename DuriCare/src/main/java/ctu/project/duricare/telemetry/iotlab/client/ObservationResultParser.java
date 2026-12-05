package ctu.project.duricare.telemetry.iotlab.client;

import java.text.Normalizer;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.Locale;
import java.util.regex.Pattern;

import ctu.project.duricare.telemetry.iotlab.exception.IotLabException;

public final class ObservationResultParser {
    private ObservationResultParser() {
    }

    private static final Pattern NUMBER = Pattern
            .compile("^([+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)(?:[eE][+-]?\\d+)?)(?:\\s+(.+))?$");

    public enum Classification {
        NUMERIC, NON_NUMERIC, MALFORMED
    }

    public record Result(Classification classification, Double value, String unit) {
    }

    public static Result parse(String raw) {
        if (raw == null || raw.isBlank() || raw.length() > 512) {
            return malformed();
        }
        String value = raw.strip();
        var matcher = NUMBER.matcher(value);
        if (!matcher.matches()) {
            return Character.isLetter(value.codePointAt(0)) && !value.matches("(?i)[+-]?(nan|infinity).*")
                    ? new Result(Classification.NON_NUMERIC, null, null)
                    : malformed();
        }
        try {
            double number = Double.parseDouble(matcher.group(1));
            String unit = matcher.group(2) == null ? "" : matcher.group(2).strip();
            if (!Double.isFinite(number) || unit.matches(".*[\\p{Cntrl}].*") || unit.matches("[\\d.+-].*")) {
                return malformed();
            }
            return new Result(Classification.NUMERIC, number, unit);
        } catch (RuntimeException invalid) {
            return malformed();
        }
    }

    private static Result malformed() {
        return new Result(Classification.MALFORMED, null, null);
    }

    public static String normalizeUnit(String unit) {
        return unit == null ? "" : Normalizer.normalize(unit, Normalizer.Form.NFC).strip().toLowerCase(Locale.ROOT);
    }

    public static boolean matchesUnit(String actual, String expected) {
        String normalizedActual = normalizeUnit(actual);
        String normalizedExpected = normalizeUnit(expected);
        if (normalizedExpected.equals("none")) {
            return normalizedActual.isEmpty();
        }
        return !normalizedActual.isEmpty() && normalizedActual.equals(normalizedExpected);
    }

    public static Instant timestamp(String value) {
        try {
            return ZonedDateTime.parse(value).toInstant();
        } catch (RuntimeException invalid) {
            throw new IotLabException("OBSERVATION_TIMESTAMP_INVALID");
        }
    }
}
