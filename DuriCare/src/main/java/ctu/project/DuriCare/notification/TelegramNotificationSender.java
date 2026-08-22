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

    private final RestTemplate restTemplate = new RestTemplate();

    @Override
    public void send(String message) {
        String url = "https://api.telegram.org/bot" + botToken + "/sendMessage";

        try {
            restTemplate.postForEntity(url, Map.of("chat_id", chatId, "text", message), Void.class);
        } catch (Exception exception) {
            log.error("Failed to send Telegram notification", exception);
        }
    }
}
