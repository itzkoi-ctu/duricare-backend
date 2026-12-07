package ctu.project.duricare.notification.service;

import java.util.Optional;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import ctu.project.duricare.care.planning.dto.CareReminderTarget;
import ctu.project.duricare.care.planning.service.CareReminderTransport;
import ctu.project.duricare.notification.client.TelegramBotClient;
import ctu.project.duricare.notification.config.NotificationProperties;
import ctu.project.duricare.notification.dto.BotReply;
import ctu.project.duricare.notification.repository.NotificationRepository;

/** Reuses verified private binding/transport, never the alert router or legacy shared destination. */
@Component
public final class CareReminderTransportAdapter implements CareReminderTransport {
    private final NotificationRepository repository;
    private final NotificationProperties properties;
    private final NotificationAccess access;
    private final TelegramBotClient client;

    public CareReminderTransportAdapter(NotificationRepository repository, NotificationProperties properties,
            NotificationAccess access, TelegramBotClient client) {
        this.repository = repository;
        this.properties = properties;
        this.access = access;
        this.client = client;
    }

    @Override
    public Optional<CareReminderTarget> current(long actor, long farm, long zone) {
        if (!properties.enabled()) {
            return Optional.empty();
        }
        try {
            var user = access.background(actor, false);
            if (repository.zoneFarm(zone, user) != farm) {
                return Optional.empty();
            }
            var binding = repository.binding(user, false, false, java.time.Instant.now());
            if (!binding.status().equals("ACTIVE") || binding.epoch() != user.epoch() || binding.chatId() == null) {
                return Optional.empty();
            }
            return Optional.of(new CareReminderTarget(Long.toString(binding.chatId()), binding.generation()));
        } catch (RuntimeException unavailableOrRevoked) {
            return Optional.empty();
        }
    }

    @Override
    public String send(CareReminderTarget target, String message) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("CCP_NETWORK_TRANSACTION_FORBIDDEN");
        }
        return client.send(new BotReply(target.privateChatId(), message, null)).state();
    }
}
