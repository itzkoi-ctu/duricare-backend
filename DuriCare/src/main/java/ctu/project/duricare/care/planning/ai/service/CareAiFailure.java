package ctu.project.duricare.care.planning.ai.service;

public final class CareAiFailure extends RuntimeException {
    private final int status;
    private final CareAiOutputDiagnostic diagnostic;

    public CareAiFailure(int status, String code) {
        this(status, code, null);
    }

    public CareAiFailure(int status, String code, CareAiOutputDiagnostic diagnostic) {
        super(code);
        this.status = status;
        this.diagnostic = diagnostic;
    }

    public CareAiOutputDiagnostic diagnostic() {
        return diagnostic;
    }

    public int status() {
        return status;
    }
}
