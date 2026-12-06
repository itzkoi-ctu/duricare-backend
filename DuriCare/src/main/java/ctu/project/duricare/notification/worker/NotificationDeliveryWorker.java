package ctu.project.duricare.notification.worker;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.notification.client.TelegramBotClient;
import ctu.project.duricare.notification.config.NotificationProperties;
import ctu.project.duricare.notification.dto.BotReply;
import ctu.project.duricare.notification.repository.NotificationDeliveryRepository;
import ctu.project.duricare.notification.service.NotificationPolicy;
import ctu.project.duricare.notification.service.NotificationText;

public final class NotificationDeliveryWorker {
    private static final Logger LOG = LoggerFactory.getLogger(NotificationDeliveryWorker.class);
    private final NotificationDeliveryRepository repository;
    private final NotificationProperties properties;
    private final NotificationPolicy policy;
    private final TransactionTemplate transactions;
    private final TelegramBotClient client;
    private final String legacyChat;
    private final Clock clock;

    public NotificationDeliveryWorker(NotificationDeliveryRepository repository, NotificationProperties properties,
            NotificationPolicy policy, TransactionTemplate transactions, TelegramBotClient client, String legacyChat,
            Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.policy = policy;
        this.transactions = transactions;
        this.client = client;
        this.legacyChat = legacyChat;
        this.clock = clock;
    }

    @Scheduled(scheduler = "notificationZoneScheduler", fixedDelayString = "${notification.zone.worker-delay-ms:1000}", initialDelayString = "${notification.zone.worker-delay-ms:1000}")
    public void tick() {
        if (!properties.enabled()) {
            return;
        }
        try {
            policy.requireReady();
            for (int i = 0; i < 10; i++) {
                var claimed = transactions
                        .execute(tx -> repository.claim(clock.instant(), properties.adminCopy(), legacyChat));
                if (claimed == null) {
                    return;
                }
                var result = client
                        .send(new BotReply(claimed.target().chatId(), NotificationText.render(claimed.target()), null));
                transactions
                        .executeWithoutResult(tx -> repository.complete(claimed.delivery(), result, clock.instant()));
            }
        } catch (RuntimeException failure) {
            // No raw transport exception, URL, token, chat ID or private message in diagnostics.
            LOG.warn("Notification delivery cycle incomplete; pending/unknown state retained");
        }
    }
}
