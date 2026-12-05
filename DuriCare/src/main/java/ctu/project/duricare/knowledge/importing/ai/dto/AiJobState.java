package ctu.project.duricare.knowledge.importing.ai.dto;

import java.time.Instant;
import java.util.UUID;

import tools.jackson.databind.JsonNode;

/** Immutable job/attempt identity shared by lifecycle and worker. */
public final class AiJobState {
    private AiJobState() {
    }
    public record Job(long actor, UUID id, UUID importId, String state, long version, Instant accepted, Instant updated,
            Instant deadline, Instant expires, int attempts, String extractionHash, String mapHash,
            String selectionHash, String resultHash, String reason, JsonNode binding, JsonNode summary) {
    }
    public record Dispatch(Job job, long epoch, int ordinal, String envelope, boolean repair) {
    }
    public record JobKey(long actor, UUID operationId) {
    }
}
