package ctu.project.duricare.notification.service;

import java.time.Clock;

import org.springframework.transaction.support.TransactionSynchronizationManager;

import ctu.project.duricare.notification.client.TelegramNotificationSender;
import ctu.project.duricare.notification.config.NotificationProperties;
import ctu.project.duricare.notification.dto.ZoneNotification;
import ctu.project.duricare.notification.exception.NotificationFailure;
import ctu.project.duricare.notification.repository.NotificationDeliveryRepository;

public final class NotificationRouter implements NotificationSender {
    private final TelegramNotificationSender legacy;
    private final NotificationDeliveryRepository deliveries;
    private final NotificationPolicy policy;
    private final NotificationProperties properties;
    private final String legacyChat;
    private final Clock clock;

    public NotificationRouter(TelegramNotificationSender legacy, NotificationDeliveryRepository deliveries,
            NotificationPolicy policy, NotificationProperties properties, String legacyChat, Clock clock) {
        this.legacy = legacy;
        this.deliveries = deliveries;
        this.policy = policy;
        this.properties = properties;
        this.legacyChat = legacyChat;
        this.clock = clock;
    }

    @Override
    public void send(String message) {
        legacy.send(message);
    }

    @Override
    public boolean scoped() {
        return properties.enabled();
    }

    @Override
    public boolean route(ZoneNotification event) {
        if (!properties.enabled()) {
            return false;
        }
        policy.requireReady();
        if (!TransactionSynchronizationManager.isActualTransactionActive() || event.alertId() == null
                || event.zoneId() == null || event.farmId() == null
                || !(event.kind().equals("HARD") || event.kind().equals("AGENTIC"))) {
            throw new NotificationFailure(503, "NF_STORE_UNAVAILABLE");
        }
        deliveries.enqueue(event, properties.adminCopy(), legacyChat, clock.instant());
        return true;
    }
}
