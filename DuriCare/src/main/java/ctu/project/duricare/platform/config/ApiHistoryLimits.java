package ctu.project.duricare.platform.config;

import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Response caps; defaults and environment bindings live in application.yml.
 */
@Component
@Getter
public class ApiHistoryLimits {
    private final int sensorMaxDays;
    private final int sensorMaxRecords;
    private final int conversationMaxRecords;
    private final int messageMaxRecords;

    public ApiHistoryLimits(@Value("${api.history.sensor-max-days}") int sensorMaxDays,
            @Value("${api.history.sensor-max-records}") int sensorMaxRecords,
            @Value("${api.history.conversation-max-records}") int conversationMaxRecords,
            @Value("${api.history.message-max-records}") int messageMaxRecords) {
        if (sensorMaxDays < 1) {
            throw new IllegalArgumentException("api.history.sensor-max-days must be positive");
        }
        validateRecordLimit("sensor-max-records", sensorMaxRecords);
        validateRecordLimit("conversation-max-records", conversationMaxRecords);
        validateRecordLimit("message-max-records", messageMaxRecords);
        this.sensorMaxDays = sensorMaxDays;
        this.sensorMaxRecords = sensorMaxRecords;
        this.conversationMaxRecords = conversationMaxRecords;
        this.messageMaxRecords = messageMaxRecords;
    }

    private static void validateRecordLimit(String name, int value) {
        // Reserve one row for overflow detection, without integer overflow or an unlimited mode.
        if (value < 1 || value == Integer.MAX_VALUE) {
            throw new IllegalArgumentException(
                    "api.history." + name + " must be positive and less than " + Integer.MAX_VALUE);
        }
    }
}
