package ctu.project.duricare.farm.setup.exception;

import java.util.List;

/** Safe protocol errors never retain user values, parser exceptions or SQL messages. */
public final class FarmSetupFailure extends RuntimeException {
    public record FieldError(String field, String code, String message) {
    }
    private final int status;
    private final List<FieldError> fields;
    public FarmSetupFailure(int status, String code) {
        this(status, code, List.of());
    }
    public FarmSetupFailure(int status, String code, List<FieldError> fields) {
        super(code);
        this.status = status;
        this.fields = List.copyOf(fields);
    }
    public int status() {
        return status;
    }
    public String code() {
        return getMessage();
    }
    public List<FieldError> fields() {
        return fields;
    }
    public static FieldError field(String field, String code) {
        return new FieldError(field, code, "Invalid field");
    }
    public static FarmSetupFailure invalid(String field, String code) {
        return new FarmSetupFailure(400, "FS_VALIDATION", List.of(field(field, code)));
    }
}
