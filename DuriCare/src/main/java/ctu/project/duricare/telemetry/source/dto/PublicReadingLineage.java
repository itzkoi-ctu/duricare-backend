package ctu.project.duricare.telemetry.source.dto;

/** Public registry labels for one exact stored reading; never includes an external address or secret. */
public record PublicReadingLineage(Long readingId, Long streamId, Long assignmentId, String publicProviderLabel,
        String publicStreamLabel) {
}
