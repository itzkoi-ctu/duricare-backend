package ctu.project.DuriCare.agent.tool;

import java.time.Instant;

public record CareHistoryEntry(
        String actionType,
        String note,
        String performedBy,
        Instant performedAt) {
}
