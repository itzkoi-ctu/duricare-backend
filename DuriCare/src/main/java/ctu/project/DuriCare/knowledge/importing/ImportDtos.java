package ctu.project.DuriCare.knowledge.importing;

import com.fasterxml.jackson.annotation.JsonProperty;
import ctu.project.DuriCare.knowledge.governance.GovernanceDtos;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** C0-v2 wire records. Kept separate from existing manual draft DTOs. */
public final class ImportDtos {
    private ImportDtos() { }

    public record ChunkInput(@JsonProperty(required = true) UUID clientChunkKey,
            @JsonProperty(required = true) String title,
            @JsonProperty(required = true) String topic,
            @JsonProperty(required = true) String stage,
            @JsonProperty(required = true) String content,
            @JsonProperty(required = true) String originalExcerpt,
            @JsonProperty(required = true) String locator,
            @JsonProperty(required = true) String applicabilityNotes,
            @JsonProperty(required = true) String measurementNotes) { }

    public record Span(@JsonProperty(required = true) Long segmentId,
            @JsonProperty(required = true) Long start,
            @JsonProperty(required = true) Long end) { }

    public record Binding(@JsonProperty(required = true) UUID clientChunkKey,
            @JsonProperty(required = true) List<Span> selectedSpans,
            @JsonProperty(required = true) String locatorStatus) { }

    public record ConfirmRequest(@JsonProperty(required = true) UUID requestId,
            @JsonProperty(required = true) Long version,
            @JsonProperty(required = true) Boolean reviewConfirmed,
            @JsonProperty(required = true) GovernanceDtos.Metadata metadata,
            @JsonProperty(required = true) List<ChunkInput> chunks,
            @JsonProperty(required = true) List<Binding> bindings,
            @JsonProperty(required = false) tools.jackson.databind.JsonNode origin) {
        public ConfirmRequest(UUID requestId, Long version, Boolean reviewConfirmed, GovernanceDtos.Metadata metadata,
                              List<ChunkInput> chunks, List<Binding> bindings) {
            this(requestId, version, reviewConfirmed, metadata, chunks, bindings, null);
        }

        @com.fasterxml.jackson.annotation.JsonCreator(mode = com.fasterxml.jackson.annotation.JsonCreator.Mode.DELEGATING)
        public static ConfirmRequest fromJson(tools.jackson.databind.JsonNode input) {
            if (!input.isObject()) throw new ImportFailure(400, "invalid_request");
            var fields = ((tools.jackson.databind.node.ObjectNode) input).deepCopy();
            var origin = fields.remove("origin");
            var legacy = ImportJson.JSON.treeToValue(fields, LegacyConfirmRequest.class);
            return new ConfirmRequest(legacy.requestId(), legacy.version(), legacy.reviewConfirmed(), legacy.metadata(),
                    legacy.chunks(), legacy.bindings(), origin);
        }
    }

    private record LegacyConfirmRequest(@JsonProperty(required = true) UUID requestId,
            @JsonProperty(required = true) Long version, @JsonProperty(required = true) Boolean reviewConfirmed,
            @JsonProperty(required = true) GovernanceDtos.Metadata metadata,
            @JsonProperty(required = true) List<ChunkInput> chunks,
            @JsonProperty(required = true) List<Binding> bindings) { }

    public record FieldError(@JsonProperty(required = true) String field,
            @JsonProperty(required = true) String code,
            @JsonProperty(required = true) String message) { }

    public record Error(@JsonProperty(required = true) String error,
            @JsonProperty(required = true) String code,
            @JsonProperty(required = true) String message,
            @JsonProperty(required = true) List<FieldError> fieldErrors) { }

    public record AuthError(@JsonProperty(required = true) String error) { }

    public record FileInfo(@JsonProperty(required = true) String displayName,
            @JsonProperty(required = true) String mediaType,
            @JsonProperty(required = true) Long bytes,
            @JsonProperty(required = true) String sha256) { }

    public record Locator(@JsonProperty(required = true) String kind,
            @JsonProperty(required = true) String display,
            @JsonProperty(required = true) Long lineStart,
            @JsonProperty(required = true) Long lineEnd,
            @JsonProperty(required = true) Long pageStart,
            @JsonProperty(required = true) Long pageEnd,
            @JsonProperty(required = true) Long paragraph,
            @JsonProperty(required = true) Long table,
            @JsonProperty(required = true) Long row,
            @JsonProperty(required = true) Long cell,
            @JsonProperty(required = true) String heading) { }

    public record Segment(@JsonProperty(required = true) Long id,
            @JsonProperty(required = true) Long start,
            @JsonProperty(required = true) Long end,
            @JsonProperty(required = true) Locator locator) { }

    public record Counters(@JsonProperty(required = true) Long utf16Units,
            @JsonProperty(required = true) Long utf8Bytes,
            @JsonProperty(required = true) Long segments,
            @JsonProperty(required = true) Long pages,
            @JsonProperty(required = true) Long paragraphs,
            @JsonProperty(required = true) Long tables,
            @JsonProperty(required = true) Long cells,
            @JsonProperty(required = true) Long zipEntries,
            @JsonProperty(required = true) Long inflatedBytes) { }

    public record Extraction(@JsonProperty(required = true) String parser,
            @JsonProperty(required = true) String parserVersion,
            @JsonProperty(required = true) String normalization,
            @JsonProperty(required = true) String text,
            @JsonProperty(required = true) String textSha256,
            @JsonProperty(required = true) List<Segment> segments,
            @JsonProperty(required = true) List<String> warnings,
            @JsonProperty(required = true) Counters counters,
            @JsonProperty(required = true) Boolean truncated) { }

    public record ProposedChunk(@JsonProperty(required = true) Long proposalId,
            @JsonProperty(required = true) String title,
            @JsonProperty(required = true) Object topic,
            @JsonProperty(required = true) Object stage,
            @JsonProperty(required = true) String content,
            @JsonProperty(required = true) String originalExcerpt,
            @JsonProperty(required = true) String locator,
            @JsonProperty(required = true) List<Span> selectedSpans) { }

    public record MetadataSuggestion(@JsonProperty(required = true) Object title,
            @JsonProperty(required = true) Object sourceType,
            @JsonProperty(required = true) String proposedTier) { }

    public record ChunkMapping(@JsonProperty(required = true) UUID clientChunkKey,
            @JsonProperty(required = true) UUID chunkId) { }

    public record ConfirmReceipt(@JsonProperty(required = true) UUID importId,
            @JsonProperty(required = true) UUID documentId,
            @JsonProperty(required = true) UUID snapshotId,
            @JsonProperty(required = true) Instant confirmedAt,
            @JsonProperty(required = true) UUID requestId,
            @JsonProperty(required = true) Boolean replayed,
            @JsonProperty(required = true) GovernanceDtos.CreatedResponse created,
            @JsonProperty(required = true) List<ChunkMapping> chunkMappings) { }

    public record PreviewSession(@JsonProperty(required = true) UUID id,
            @JsonProperty(required = true) Long version,
            @JsonProperty(required = true) String state,
            @JsonProperty(required = true) Instant createdAt,
            @JsonProperty(required = true) Instant expiresAt,
            @JsonProperty(required = true) Instant purgeAfter,
            @JsonProperty(required = true) FileInfo file,
            @JsonProperty(required = true) Extraction extraction,
            @JsonProperty(required = true) MetadataSuggestion metadataSuggestion,
            @JsonProperty(required = true) List<ProposedChunk> proposals,
            @JsonProperty(required = true) String chunkingStatus,
            @JsonProperty(required = true) ConfirmReceipt receipt) { }

    public record SessionSummary(@JsonProperty(required = true) UUID id,
            @JsonProperty(required = true) Long version,
            @JsonProperty(required = true) String state,
            @JsonProperty(required = true) Instant createdAt,
            @JsonProperty(required = true) Instant expiresAt,
            @JsonProperty(required = true) Instant purgeAfter,
            @JsonProperty(required = true) FileInfo file) { }

    public record SessionPage(@JsonProperty(required = true) List<SessionSummary> content,
            @JsonProperty(required = true) Long page,
            @JsonProperty(required = true) Long size,
            @JsonProperty(required = true) Long totalElements,
            @JsonProperty(required = true) Long totalPages) { }

    public record Limits(@JsonProperty(required = true) Long fileBytes,
            @JsonProperty(required = true) Long requestBytes,
            @JsonProperty(required = true) Long confirmBytes,
            @JsonProperty(required = true) Long extractedUtf16Units,
            @JsonProperty(required = true) Long pages,
            @JsonProperty(required = true) Long chunks,
            @JsonProperty(required = true) Long chunkUtf16Units,
            @JsonProperty(required = true) Long previewTtlSeconds) { }

    public record Capabilities(@JsonProperty(required = true) Boolean enabled,
            @JsonProperty(required = true) List<String> formats,
            @JsonProperty(required = true) Boolean ocr,
            @JsonProperty(required = true) Long maxFiles,
            @JsonProperty(required = true) Limits limits) { }

    public record ChunkLineage(@JsonProperty(required = true) UUID chunkId,
            @JsonProperty(required = true) String contentSha256,
            @JsonProperty(required = true) String locator,
            @JsonProperty(required = true) String locatorStatus,
            @JsonProperty(required = true) List<Span> selectedSpans) { }

    public record Snapshot(@JsonProperty(required = true) UUID id,
            @JsonProperty(required = true) UUID revisionId,
            @JsonProperty(required = true) Long draftSaveSequence,
            @JsonProperty(required = true) String metadataSha256,
            @JsonProperty(required = true) String chunksSha256,
            @JsonProperty(required = true) Instant savedAt,
            @JsonProperty(required = true) Long actorUserId,
            @JsonProperty(required = true) Long omittedUtf16Units,
            @JsonProperty(required = true) List<ChunkLineage> chunks) { }

    public record Document(@JsonProperty(required = true) UUID id,
            @JsonProperty(required = true) UUID importId,
            @JsonProperty(required = true) UUID sourceId,
            @JsonProperty(required = true) Instant createdAt,
            @JsonProperty(required = true) FileInfo file,
            @JsonProperty(required = true) Extraction extraction) { }

    public record ProvenanceView(@JsonProperty(required = true) String origin,
            @JsonProperty(required = true) String status,
            @JsonProperty(required = true) UUID revisionId,
            @JsonProperty(required = true) Document document,
            @JsonProperty(required = true) Snapshot snapshot) { }
}
