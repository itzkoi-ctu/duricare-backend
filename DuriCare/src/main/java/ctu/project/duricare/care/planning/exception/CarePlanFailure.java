package ctu.project.duricare.care.planning.exception;

/** Safe wire code only; no SQL, credentials or provider response in the message. */
public final class CarePlanFailure extends RuntimeException {
    private final int status;
    private final String field;

    public CarePlanFailure(int status, String code) {
        this(status, code, null);
    }

    public CarePlanFailure(int status, String code, String field) {
        super(code);
        this.status = status;
        this.field = field;
    }

    public int status() {
        return status;
    }

    public String field() {
        return field;
    }

    public static CarePlanFailure invalid(String field) {
        return new CarePlanFailure(400, "CCP_INVALID_REQUEST", field);
    }

    public static CarePlanFailure conflict(String code) {
        return new CarePlanFailure(409, code);
    }
}
