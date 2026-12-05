package ctu.project.duricare.telemetry.source.exception;

import java.util.List;

/** Controlled ZS-1 errors never retain an SQL cause, request value or provider response. */
public final class ZoneSourceFailure extends RuntimeException {
    public record Field(String field, String code) {
    }
    private final int status;
    private final String code;
    private final List<Field> fields;
    public ZoneSourceFailure(int status, String code) {
        this(status, code, List.of());
    }
    public ZoneSourceFailure(int status, String code, List<Field> fields) {
        super(code);
        this.status = status;
        this.code = code;
        this.fields = List.copyOf(fields);
    }
    public int status() {
        return status;
    }
    public String code() {
        return code;
    }
    public List<Field> fields() {
        return fields;
    }
    public static ZoneSourceFailure invalid(String field) {
        return new ZoneSourceFailure(400, "ZS_REQUEST_INVALID", List.of(new Field(field, "INVALID")));
    }
    public static ZoneSourceFailure conflict(String code) {
        return new ZoneSourceFailure(409, code);
    }
}
