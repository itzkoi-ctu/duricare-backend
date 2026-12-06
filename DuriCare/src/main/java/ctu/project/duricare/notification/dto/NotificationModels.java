package ctu.project.duricare.notification.dto;

import java.time.Instant;
import java.util.UUID;

public final class NotificationModels {
    private NotificationModels() {
    }

    public record Actor(long id, String role, Long farmId, long epoch, boolean enabled) {
    }
    public record Binding(long actorId, Long telegramId, Long chatId, String status, long generation, long epoch) {
    }
    public record Intent(UUID id, long actorId, String status, long version, long bindingGeneration, long epoch,
            Instant expiresAt, Long telegramId, Long chatId, String label) {
    }
    public record Subscription(long zoneId, String zoneCode, long farmId, boolean hardAlerts, boolean agenticAlerts,
            long version) {
    }
    public record Delivery(UUID id, long alertId, long zoneId, long farmId, Long actorId, Long bindingGeneration,
            String kind, String destination, int attempts, long fence, Instant expiresAt) {
    }
    public record SendTarget(String chatId, String text, String zoneCode, long farmId, Instant createdAt, String kind) {
    }
    public record TelegramResult(String state, Long messageId, Integer retryAfter, String code) {
    }
}
