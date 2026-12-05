package ctu.project.duricare.farm.layout.exception;

/** Safe machine-readable failures; never embeds user payloads or database details. */
public final class FarmVisualFailure extends RuntimeException {
    private final int status;
    private final String code;

    public FarmVisualFailure(int status, String code) {
        super(code);
        this.status = status;
        this.code = code;
    }

    public int status() {
        return status;
    }
    public String code() {
        return code;
    }

    public static FarmVisualFailure invalid(String code) {
        return new FarmVisualFailure(400, code);
    }
}
