package ctu.project.duricare.notification.controller;

import java.io.IOException;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.notification.exception.NotificationFailure;
import ctu.project.duricare.notification.service.NotificationPolicy;
import ctu.project.duricare.notification.service.NotificationWebhookService;

@RestController
public class TelegramWebhookController {
    private final NotificationPolicy policy;
    private final NotificationWebhookService service;

    public TelegramWebhookController(NotificationPolicy policy, NotificationWebhookService service) {
        this.policy = policy;
        this.service = service;
    }

    @ModelAttribute
    public void noStore(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    @PostMapping("/api/notifications/telegram/webhook")
    public Map<String, Boolean> receive(HttpServletRequest request) throws IOException {
        policy.authenticateWebhook(request.getHeader("X-Telegram-Bot-Api-Secret-Token"));
        byte[] body = request.getInputStream().readNBytes(65537);
        if (body.length > 65536) {
            throw new NotificationFailure(413, "NF_VALIDATION");
        }
        service.receive(body);
        return Map.of("ok", true);
    }
}
