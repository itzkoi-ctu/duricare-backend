package ctu.project.DuriCare.knowledge.governance;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonProperty;
import ctu.project.DuriCare.agent.knowledge.KnowledgeEntry.Tier;
import ctu.project.DuriCare.agent.knowledge.KnowledgeEntry.Topic;
import ctu.project.DuriCare.device.enums.GrowthStage;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class GovernanceDtos {
    private GovernanceDtos() {}

    public record Metadata(String title, String authors, String publisher, SourceType sourceType,
                           Integer year, String edition, String sourceUrl, String evidenceReference,
                           String provenanceNotes, Tier proposedTier, String proposedTierRationale) {
        @JsonAnySetter
        public void unknown(String key, Object value) { throw new IllegalArgumentException("Unknown governance field"); }
    }

    public record Chunk(UUID chunkId, String title, Topic topic,
                        @JsonProperty(required = true) GrowthStage stage,
                        String content, String originalExcerpt, String locator,
                        String applicabilityNotes, String measurementNotes) {
        @JsonAnySetter
        public void unknown(String key, Object value) { throw new IllegalArgumentException("Unknown governance field"); }
    }

    public record CreateRequest(Metadata metadata, List<Chunk> chunks) {
        @JsonAnySetter
        public void unknown(String key, Object value) { throw new IllegalArgumentException("Unknown governance field"); }
    }

    public record SaveRequest(Long version, Metadata metadata, List<Chunk> chunks) {
        @JsonAnySetter
        public void unknown(String key, Object value) { throw new IllegalArgumentException("Unknown governance field"); }
    }

    public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {}
    public record RevisionSummary(UUID id, UUID sourceId, int revisionNumber, RevisionStatus status,
                                  String title, long version, Instant submittedAt, Instant updatedAt) {}
    public record SourceResponse(UUID id, Long ownerUserId, String ownerDisplayName, Instant createdAt,
                                 Instant updatedAt, long version, RevisionSummary latestRevision,
                                 UUID latestRevisionId) {}
    public record ChunkResponse(UUID chunkId, int position, String title, Topic topic, GrowthStage stage,
                                String content, String originalExcerpt, String locator,
                                String applicabilityNotes, String measurementNotes) {}
    public record RevisionResponse(UUID id, UUID sourceId, int revisionNumber, RevisionStatus status,
                                   String title, long version, Instant submittedAt, Instant updatedAt,
                                   UUID baseRevisionId, Metadata metadata, List<ChunkResponse> chunks,
                                   Instant createdAt, Instant closedAt, String tierPolicyVersion,
                                   Tier assessedTier, String tierRationale, Object activeAssignment, Object decision) {}
    public record CreatedResponse(SourceResponse source, RevisionResponse revision) {}
    public record AuditResponse(UUID id, UUID sourceId, UUID revisionId, UUID assignmentId,
                               Long actorUserId, String actorDisplayName, Instant occurredAt, String action,
                               RevisionStatus previousStatus, RevisionStatus newStatus, String reason,
                               Long previousVersion, Long newVersion, Map<String, Object> metadata) {}
    public record FieldError(String field, String code, String message) {}
}
