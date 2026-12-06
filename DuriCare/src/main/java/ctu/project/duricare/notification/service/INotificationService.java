package ctu.project.duricare.notification.service;

import java.util.UUID;

import ctu.project.duricare.notification.dto.NotificationDtos.IntentState;
import ctu.project.duricare.notification.dto.NotificationDtos.LinkCreated;
import ctu.project.duricare.notification.dto.NotificationDtos.SubscriptionView;
import ctu.project.duricare.notification.dto.NotificationDtos.Subscriptions;
import ctu.project.duricare.notification.dto.NotificationDtos.TelegramState;

public interface INotificationService {
    TelegramState state();
    LinkCreated createLink();
    IntentState intent(UUID id);
    TelegramState confirm(UUID id, long expectedVersion, long expectedBindingVersion);
    TelegramState disconnect(long expectedBindingVersion);
    Subscriptions subscriptions(Long farm, long after, int limit);
    SubscriptionView subscribe(long zone, long version, boolean hard, boolean agentic);
}
