package ctu.project.duricare.notification.dto;

/** Stable domain identifiers, never parsed from a formatted message or chosen by a model. */
public record ZoneNotification(Long alertId, Long zoneId, Long farmId, String kind, String legacyMessage) {
}
