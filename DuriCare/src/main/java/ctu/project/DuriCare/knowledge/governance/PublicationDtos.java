package ctu.project.DuriCare.knowledge.governance;

import java.time.Instant;
import java.util.*;

/**
 * Approved RAG-PUB-001 wire records. No entities/private review metadata on the wire.
 */
public final class PublicationDtos {
    private PublicationDtos() {
    }

    public record PublishRequest(UUID requestId, Long version, UUID revisionId, Long revisionVersion,
                                 String reason, Boolean disclosureConfirmed) {
    }

    public record RetryRequest(UUID requestId, Long version, String reason) {
    }

    public record Head(UUID sourceId, long version, long generation, UUID activePublicationId,
                       UUID pendingPublicationId, Instant updatedAt) {
    }

    public record Summary(UUID id, UUID sourceId, UUID revisionId, int revisionNumber, long generation,
                          String status, String sourceTitle, String assessedTier, int chunkCount, String manifestHash,
                          Instant createdAt, Instant activatedAt, Instant revokedAt, UUID latestJobId) {
    }

    public record Fingerprint(int projectionVersion, String embeddingModelId, String embeddingModelRevision,
                              int dimension, String distance, String collection) {
    }

    public record Job(UUID id, UUID publicationId, String kind, String status, String phase, long claimCount,
                      int maxClaims, Instant nextAttemptAt, Instant createdAt, Instant updatedAt, String errorCode) {
    }

    public record Run(UUID id, UUID jobId, UUID publicationId, long fence, String status, Instant startedAt,
                      Instant finishedAt, int expectedPoints, int verifiedPoints, String receiptHash,
                      String errorCode) {
    }

    public record Page<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
    }

    public record Detail(Head head, Summary publication, Map<String, Object> manifest,
                         Fingerprint fingerprint, UUID acceptedIndexRunId, Page<Job> jobs) {
    }

    public record JobDetail(Head head, Job job, Map<String, Object> cleanupTarget, Page<Run> runs) {
    }

    public record Receipt(UUID requestId, String operation, Instant committedAt, boolean replayed,
                          Head head, Summary publication, Job job) {
        Receipt replay() {
            return new Receipt(requestId, operation, committedAt, true, head, publication, job);
        }
    }

    public record OperationReceipt(UUID requestId, String operation, Instant committedAt, int responseStatus,
                                   Receipt response) {
    }

    public record Event(UUID id, UUID publicationId, UUID sourceId, UUID jobId, UUID runId, Long actorUserId,
                        String actorKind, String action, String reason, Instant occurredAt, String previousStatus,
                        String newStatus) {
    }

    public record FieldError(String field, String code, String message) {
    }

    public record Error(String error, String code, String message, List<FieldError> fieldErrors) {
    }
}
