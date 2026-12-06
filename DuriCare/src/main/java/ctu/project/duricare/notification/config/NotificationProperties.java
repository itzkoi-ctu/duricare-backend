package ctu.project.duricare.notification.config;

/** Secrets must never be included in generated diagnostic strings. */
public final class NotificationProperties {
    private final boolean enabled;
    private final boolean adminCopy;
    private final String botUsername;
    private final String webhookSecret;

    public NotificationProperties(boolean enabled, boolean adminCopy, String botUsername, String webhookSecret) {
        this.enabled = enabled;
        this.adminCopy = adminCopy;
        this.botUsername = botUsername;
        this.webhookSecret = webhookSecret;
    }

    public boolean enabled() {
        return enabled;
    }
    public boolean adminCopy() {
        return adminCopy;
    }
    public String botUsername() {
        return botUsername;
    }
    public String webhookSecret() {
        return webhookSecret;
    }

    @Override
    public String toString() {
        return "NotificationProperties[enabled=" + enabled + ", secrets=REDACTED]";
    }
}
