package ctu.project.duricare.care.planning.exception;

/** Safe wire code with optional internal validation metadata. */
public final class CarePlanFailure extends RuntimeException {
    public enum ValidationReason {
        REQUIRED_INPUT, EVENT_CONSTRAINT_LOOKUP, PRODUCT_LOOKUP, PRODUCT_DOSE, PRODUCT_MIXTURE, EVENT_NUTRIENTS
    }

    private final int status;
    private final String field;
    private final ValidationReason validationReason;

    public CarePlanFailure(int status, String code) {
        this(status, code, null);
    }

    public CarePlanFailure(int status, String code, String field) {
        this(status, code, field, null, null);
    }

    private CarePlanFailure(int status, String code, String field, ValidationReason validationReason,
            CarePlanFailure original) {
        super(code, original);
        this.status = status;
        this.field = field;
        this.validationReason = validationReason;
    }

    public CarePlanFailure withValidationReason(ValidationReason reason) {
        return new CarePlanFailure(status, getMessage(), field, reason, this);
    }

    public ValidationReason validationReason() {
        return validationReason;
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
