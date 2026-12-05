package ctu.project.duricare.telemetry.iotlab.sample.exception;

import java.util.UUID;

/** Safe codes only: never wrap a provider body, SQL text or credentials. */
public final class SampleFailure extends RuntimeException {
    public final int status;
    public final String code;
    public UUID operationId;
    public SampleFailure operation(UUID value) {
        operationId = value;
        return this;
    }
    public SampleFailure(int status, String code) {
        super(code);
        this.status = status;
        this.code = code;
    }
    public static SampleFailure invalid() {
        return new SampleFailure(400, "ITS_REQUEST_INVALID");
    }
    public static SampleFailure conflict(String code) {
        return new SampleFailure(409, code);
    }
}
