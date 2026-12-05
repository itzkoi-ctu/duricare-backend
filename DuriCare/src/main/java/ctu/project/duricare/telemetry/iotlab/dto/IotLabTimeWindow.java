package ctu.project.duricare.telemetry.iotlab.dto;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoUnit;

import ctu.project.duricare.telemetry.iotlab.exception.IotLabException;

/**
 * The platform interprets the fractional digits as milliseconds, not decimal seconds.
 */
public record IotLabTimeWindow(Instant from, Instant to) {
    private static final DateTimeFormatter WIRE = new DateTimeFormatterBuilder().appendInstant(3).toFormatter();

    public IotLabTimeWindow {
        if (from == null || to == null || from.isAfter(to)) {
            throw new IotLabException("REQUEST_ARGUMENT_INVALID");
        }
        from = floor(from);
        to = ceil(to);
    }

    public static Instant floor(Instant value) {
        return value.truncatedTo(ChronoUnit.MILLIS);
    }

    public static Instant ceil(Instant value) {
        Instant floor = floor(value);
        return floor.equals(value) ? floor : floor.plusMillis(1);
    }

    public static String format(Instant value) {
        return WIRE.format(value);
    }

    public boolean contains(Instant value) {
        return !value.isBefore(from) && !value.isAfter(to);
    }
}
