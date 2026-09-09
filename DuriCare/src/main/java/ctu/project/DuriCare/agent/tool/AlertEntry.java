package ctu.project.DuriCare.agent.tool;

import java.time.Instant;

public record AlertEntry(
        String type,
        String severity,
        String source,
        String message,
        Instant createdAt) {
}
