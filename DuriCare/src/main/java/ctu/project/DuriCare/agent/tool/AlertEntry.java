package ctu.project.DuriCare.agent.tool;

import java.time.Instant;

public record AlertEntry(
        String type,
        String severity,
        String source,
        String message,
        Instant createdAt, String error) {
    public AlertEntry(String type, String severity, String source, String message, Instant createdAt) {
        this(type, severity, source, message, createdAt, null);
    }
}
