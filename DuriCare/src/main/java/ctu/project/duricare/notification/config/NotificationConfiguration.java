package ctu.project.duricare.notification.config;

import java.time.Clock;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.notification.client.TelegramBotClient;
import ctu.project.duricare.notification.client.TelegramNotificationSender;
import ctu.project.duricare.notification.repository.NotificationDeliveryRepository;
import ctu.project.duricare.notification.repository.NotificationRepository;
import ctu.project.duricare.notification.service.NotificationAccess;
import ctu.project.duricare.notification.service.NotificationBotService;
import ctu.project.duricare.notification.service.NotificationPolicy;
import ctu.project.duricare.notification.service.NotificationRouter;
import ctu.project.duricare.notification.service.NotificationSender;
import ctu.project.duricare.notification.service.NotificationService;
import ctu.project.duricare.notification.service.NotificationWebhookService;
import ctu.project.duricare.notification.worker.NotificationDeliveryWorker;

@Configuration(proxyBeanMethods = false)
public class NotificationConfiguration {
    @Bean
    NotificationProperties notificationProperties(
            @Value("${notification.zone.enabled:${NOTIFICATION_ZONE_ENABLED:false}}") boolean enabled,
            @Value("${notification.zone.admin-copy:${NOTIFICATION_LEGACY_ADMIN_COPY_ENABLED:false}}") boolean copy,
            @Value("${notification.zone.bot-username:${TELEGRAM_BOT_USERNAME:}}") String username,
            @Value("${notification.zone.webhook-secret:${TELEGRAM_WEBHOOK_SECRET:}}") String secret) {
        return new NotificationProperties(enabled, copy, username, secret);
    }

    @Bean
    NotificationRepository notificationRepository(JdbcTemplate jdbc,
            @Value("${spring.jpa.properties.hibernate.default_schema:public}") String schema) {
        return new NotificationRepository(jdbc, schema);
    }

    @Bean
    NotificationPolicy notificationPolicy(NotificationProperties properties, NotificationRepository repository) {
        return new NotificationPolicy(properties, repository);
    }

    @Bean
    NotificationAccess notificationAccess(CurrentUserContext context, NotificationRepository repository) {
        return new NotificationAccess(context, repository);
    }

    @Bean("notificationTransactions")
    TransactionTemplate notificationTransactions(@Qualifier("transactionManager") PlatformTransactionManager manager) {
        var template = new TransactionTemplate(manager);
        template.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        template.setTimeout(10);
        return template;
    }

    @Bean
    NotificationService notificationService(NotificationRepository repository, NotificationAccess access,
            NotificationPolicy policy, NotificationProperties properties,
            @Qualifier("notificationTransactions") TransactionTemplate transactions) {
        return new NotificationService(repository, access, policy, properties, transactions, Clock.systemUTC());
    }

    @Bean
    NotificationBotService notificationBotService(NotificationRepository repository, NotificationAccess access,
            NotificationService service, NotificationPolicy policy,
            @Qualifier("notificationTransactions") TransactionTemplate transactions) {
        return new NotificationBotService(repository, access, service, policy, transactions, Clock.systemUTC());
    }

    @Bean
    NotificationWebhookService notificationWebhookService(NotificationBotService bot, TelegramBotClient client) {
        return new NotificationWebhookService(bot, client);
    }

    @Bean
    TelegramBotClient telegramBotClient(@Value("${notification.telegram.bot-token:}") String token) {
        return new TelegramBotClient(token);
    }

    @Bean
    NotificationDeliveryRepository notificationDeliveryRepository(NotificationRepository repository) {
        return new NotificationDeliveryRepository(repository);
    }

    @Bean
    NotificationSender notificationSender(TelegramNotificationSender legacy, NotificationDeliveryRepository repository,
            NotificationPolicy policy, NotificationProperties properties,
            @Value("${notification.telegram.chat-id:}") String chat) {
        return new NotificationRouter(legacy, repository, policy, properties, chat, Clock.systemUTC());
    }

    @Bean
    NotificationDeliveryWorker notificationDeliveryWorker(NotificationDeliveryRepository repository,
            NotificationProperties properties, NotificationPolicy policy,
            @Qualifier("notificationTransactions") TransactionTemplate transactions, TelegramBotClient client,
            @Value("${notification.telegram.chat-id:}") String chat) {
        return new NotificationDeliveryWorker(repository, properties, policy, transactions, client, chat,
                Clock.systemUTC());
    }

    @Bean
    SmartInitializingSingleton notificationStartup(NotificationPolicy policy, NotificationProperties properties,
            @Value("${notification.telegram.bot-token:}") String token) {
        return () -> {
            if (properties.enabled() && token.isBlank()) {
                throw new IllegalStateException("NF_PROVIDER_CONFIGURATION_REQUIRED");
            }
            policy.initialize();
        };
    }

    @Bean("notificationZoneScheduler")
    ThreadPoolTaskScheduler notificationZoneScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("notification-zone-");
        scheduler.setWaitForTasksToCompleteOnShutdown(false);
        return scheduler;
    }
}
