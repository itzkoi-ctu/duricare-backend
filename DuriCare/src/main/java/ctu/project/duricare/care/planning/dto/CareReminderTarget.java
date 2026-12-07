package ctu.project.duricare.care.planning.dto;

/** Private chat destination never serialized by a public controller or logged. */
public record CareReminderTarget(String privateChatId, long bindingGeneration) {
    @Override
    public String toString() {
        return "CareReminderTarget[REDACTED]";
    }
}
