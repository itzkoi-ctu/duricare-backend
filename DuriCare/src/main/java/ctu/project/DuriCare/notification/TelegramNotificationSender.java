package ctu.project.DuriCare.notification;

import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import lombok.extern.slf4j.Slf4j;

@Component
@Slf4j
public class TelegramNotificationSender implements NotificationSender {
    @Value("${notification.telegram.bot-token}")
    private String botToken;

    @Value("${notification.telegram.chat-id}")
    private String chatId;

    private final RestTemplate restTemplate;

    public TelegramNotificationSender() {
        var factory = new org.springframework.http.client.SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(10000);
        factory.setReadTimeout(10000);
        restTemplate = new RestTemplate(factory);
    }

    @Override
    public void send(String message) {
        String url = "https://api.telegram.org/bot" + botToken + "/sendMessage";

        try {
            var response = restTemplate.postForEntity(url, Map.of("chat_id", chatId, "text", message), Map.class);
            var body = response.getBody();
            if (body != null && Boolean.TRUE.equals(body.get("ok")) && body.get("result") instanceof Map<?, ?> result
                    && result.get("message_id") instanceof Number id)
                log.info("Telegram notification accepted messageId={}", id);
            else log.warn("Telegram notification was not acknowledged");
        } catch (Exception exception) {
            // HTTP exception messages can contain the bot token in the request URL.
            log.error("Failed to send Telegram notification (details redacted)");
        }
    }
}
