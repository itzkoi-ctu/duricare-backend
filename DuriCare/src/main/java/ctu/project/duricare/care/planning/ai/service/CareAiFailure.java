package ctu.project.duricare.care.planning.ai.service;

public final class CareAiFailure extends RuntimeException {
    private final int status;

    public CareAiFailure(int status, String code) {
        super(code);
        this.status = status;
    }

    public int status() {
        return status;
    }
}
