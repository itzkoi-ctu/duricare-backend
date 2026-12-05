package ctu.project.duricare.knowledge.importing.exception;

import java.util.List;

/** Safe protocol error; never carries input, filenames, paths or parser messages. */
public final class ImportFailure extends RuntimeException {
    public record Field(String field, String code, String message) {
    }
    private final int status;
    private final String code;
    private final List<Field> fields;

    public ImportFailure(int status, String code) {
        this(status, code, List.of());
    }
    public ImportFailure(int status, String code, List<Field> fields) {
        super(code, null, false, false);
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
}
