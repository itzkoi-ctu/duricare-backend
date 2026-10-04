package ctu.project.DuriCare.agent.tool;

import java.time.Instant;

public record CareHistoryEntry(
        String actionType,
        String note,
        String performedBy,
        Instant performedAt, String error) {
    public CareHistoryEntry(String actionType, String note, String performedBy, Instant performedAt) {
        this(actionType, note, performedBy, performedAt, null);
    }
}
