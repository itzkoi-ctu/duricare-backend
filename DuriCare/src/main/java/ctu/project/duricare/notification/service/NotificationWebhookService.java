package ctu.project.duricare.notification.service;

import ctu.project.duricare.notification.client.TelegramBotClient;
import ctu.project.duricare.notification.dto.NotificationInput;

/** Provider work starts after the inbound transaction has completed. */
public final class NotificationWebhookService {
    private final NotificationBotService bot;
    private final TelegramBotClient client;

    public NotificationWebhookService(NotificationBotService bot, TelegramBotClient client) {
        this.bot = bot;
        this.client = client;
    }

    public void receive(byte[] bytes) {
        var reply = bot.receive(bytes);
        var callback = NotificationInput.object(bytes, 65536).path("callback_query").path("id");
        if (callback.isString()) {
            client.acknowledgeCallback(callback.asString());
        }
        if (reply != null) {
            client.send(reply);
        }
    }
}
