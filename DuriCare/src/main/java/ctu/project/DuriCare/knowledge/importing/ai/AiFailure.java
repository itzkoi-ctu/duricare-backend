package ctu.project.DuriCare.knowledge.importing.ai;

/** Safe, lane-local failure. Never carries document/provider diagnostics. */
public final class AiFailure extends RuntimeException {
    private final int status;
    private final String code;
    public AiFailure(int status, String code) { super(code); this.status = status; this.code = code; }
    public int status() { return status; }
    public String code() { return code; }
}
