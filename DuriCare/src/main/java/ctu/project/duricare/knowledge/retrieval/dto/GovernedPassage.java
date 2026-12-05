package ctu.project.duricare.knowledge.retrieval.dto;

import java.util.UUID;

public record GovernedPassage(UUID sourceId, UUID revisionId, UUID publicationId, UUID chunkId, String locator,
        String contentHash, String content, String contentKind) {
}
