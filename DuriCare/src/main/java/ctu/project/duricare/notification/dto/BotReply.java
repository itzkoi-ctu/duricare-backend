package ctu.project.duricare.notification.dto;

import java.util.Map;

/** Transient transport input; never returned by the public webhook. */
public record BotReply(String chatId, String text, Map<String, Object> keyboard) {
    @Override
    public String toString() {
        return "BotReply[recipient=REDACTED]";
    }
}
