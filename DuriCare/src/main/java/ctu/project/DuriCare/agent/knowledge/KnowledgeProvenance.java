package ctu.project.DuriCare.agent.knowledge;

import java.util.UUID;

/**
 * Frozen public reference shape; attribution and content remain PG-authoritative.
 */
public record KnowledgeProvenance(String kind, UUID publicationId, UUID indexRunId,
                                  UUID sourceId, UUID revisionId, int revisionNumber, UUID chunkId, String locator,
                                  String manifestHash, String contentHash, String tierPolicyVersion) {
    public KnowledgeProvenance {
        if (!"GOVERNED".equals(kind) || publicationId == null || indexRunId == null || sourceId == null
                || revisionId == null || revisionNumber < 1 || chunkId == null || locator == null || locator.isEmpty() || locator.length() > 500
                || manifestHash == null || !manifestHash.matches("[a-f0-9]{64}")
                || contentHash == null || !contentHash.matches("[a-f0-9]{64}") || !"DURI-1B-v1".equals(tierPolicyVersion))
            throw new IllegalArgumentException("Invalid governed reference");
    }

    public String hitId() {
        return "G:" + sourceId + ":" + chunkId;
    }
}
