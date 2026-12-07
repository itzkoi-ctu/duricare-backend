package ctu.project.duricare.alerting.dto;

import java.time.Instant;

/** Historical trigger evidence, not the latest/current state of an unresolved alert. */
public record AlertAcquisitionEvidenceResponse(Integer schemaVersion, String evidenceScope, Long readingId,
        Long sensorId, String zoneCode, Double value, Instant recordAt, String source, Long streamId, Long assignmentId,
        String timeBasis, String identityAssurance, String dataBasis) {
}
