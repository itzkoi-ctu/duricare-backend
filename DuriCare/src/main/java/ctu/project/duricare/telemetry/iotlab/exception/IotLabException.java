package ctu.project.duricare.telemetry.iotlab.exception;

/**
 * Fixed internal codes only: never include remote bodies, URLs, credentials or underlying causes.
 */
public class IotLabException extends RuntimeException {
    public IotLabException(String code) {
        super(code);
    }
    public static String safeError(RuntimeException failure) {
        return failure instanceof IotLabException ? failure.getMessage() : "LOCAL_PROCESSING_FAILURE";
    }
}
