package ctu.project.duricare.alerting.dto;

import java.time.Instant;

import ctu.project.duricare.alerting.entity.AlertSource;

public record AlertResponse(Long id, String type, String severity, AlertSource source, String message,
        Instant createdAt, boolean resolved, String zoneCode, String dataBasis,
        AlertAcquisitionEvidenceResponse acquisitionEvidence) {
    public AlertResponse(Long id, String type, String severity, AlertSource source, String message, Instant createdAt,
            boolean resolved, String zoneCode) {
        this(id, type, severity, source, message, createdAt, resolved, zoneCode, null, null);
    }
}
