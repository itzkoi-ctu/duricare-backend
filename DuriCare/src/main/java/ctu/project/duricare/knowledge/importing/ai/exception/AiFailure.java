package ctu.project.duricare.knowledge.importing.ai.exception;

/** Safe, lane-local failure. Internal diagnostics are finite categories, never document/provider text. */
public final class AiFailure extends RuntimeException {
    private final int status;
    private final String code;
    public enum Diagnostic {
        FINISH_NOT_STOP, EMPTY_OUTPUT, OUTPUT_BYTES_LIMIT, JSON_INVALID, ROOT_FIELDS, SCHEMA_VERSION, OUTCOME_OR_COUNT, ITEM_FIELDS, BLOCK_IDS, BLOCK_NOT_SELECTED, BLOCK_RANGE_ORDER, TITLE_INVALID, RATIONALE_INVALID, TOPIC_INVALID, STAGE_INVALID, REVIEW_FLAGS_INVALID, SOURCE_RECONSTRUCTION, EMPTY_EXCERPT, EXCERPT_LIMIT, SPAN_LIMIT, LOCATOR_LIMIT, RESULT_SERIALIZATION, RESULT_BYTES_LIMIT, SOURCE_RECHECK_REJECTED
    }
    private final Diagnostic diagnostic;
    public AiFailure(int status, String code) {
        this(status, code, null);
    }
    public AiFailure(int status, String code, Diagnostic diagnostic) {
        super(code);
        this.status = status;
        this.code = code;
        this.diagnostic = diagnostic;
    }
    public Diagnostic diagnostic() {
        return diagnostic;
    }
    public int status() {
        return status;
    }
    public String code() {
        return code;
    }
}
