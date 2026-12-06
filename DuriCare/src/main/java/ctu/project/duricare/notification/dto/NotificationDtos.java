package ctu.project.duricare.notification.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class NotificationDtos {
    private NotificationDtos() {
    }

    public record TelegramState(String status, String bindingVersion, String maskedTelegramLabel) {
    }
    public record IntentState(UUID intentId, String status, String version, String expectedBindingVersion,
            Instant expiresAt, String maskedTelegramLabel) {
    }
    public record LinkCreated(UUID intentId, String version, Instant expiresAt, String deepLink) {
        @Override
        public String toString() {
            return "LinkCreated[intentId=" + intentId + ", deepLink=REDACTED]";
        }
    }
    public record SubscriptionView(String zoneId, String zoneCode, String farmId, boolean hardAlerts,
            boolean agenticAlerts, String version) {
    }
    public record Subscriptions(List<SubscriptionView> items, String nextAfterZoneId) {
    }
}
