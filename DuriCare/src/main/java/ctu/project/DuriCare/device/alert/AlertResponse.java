package ctu.project.DuriCare.device.alert;

import java.time.Instant;

import ctu.project.DuriCare.device.enums.AlertSource;

public record AlertResponse(Long id, String type, String severity, AlertSource source,
                            String message, Instant createdAt, boolean resolved, String zoneCode) {
}
