package ctu.project.duricare.care.planning.ai.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record CareAiRequest(String schemaVersion, UUID operationId, String farmId, String zoneId, LocalDate windowStart,
        LocalDate windowEnd, String objective, List<String> requestedKinds, String expectedProfileHash,
        String expectedCycleVersion) {
}
