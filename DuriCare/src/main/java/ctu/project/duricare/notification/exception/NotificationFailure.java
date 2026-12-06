package ctu.project.duricare.notification.exception;

public final class NotificationFailure extends RuntimeException {
    private final int status;

    public NotificationFailure(int status, String code) {
        super(code);
        this.status = status;
    }

    public int status() {
        return status;
    }

    public static NotificationFailure invalid() {
        return new NotificationFailure(400, "NF_VALIDATION");
    }
    public static NotificationFailure conflict() {
        return new NotificationFailure(409, "NF_VERSION_CONFLICT");
    }
}
