package ctu.project.duricare.knowledge.publication.dto;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Fingerprint;

/**
 * Internal immutable acquisition capability; never a REST or vector DTO.
 */
public final class PublicationWork {
    private PublicationWork() {
    }

    public record Lease(UUID sourceId, UUID publicationId, UUID jobId, UUID runId, UUID owner, long fence,
            int claimCount, long generation, String kind, Fingerprint fingerprint, Map<String, Object> manifest,
            String manifestHash, String fingerprintHash, List<UUID> cleanupRuns) {
        public Lease {
            manifest = Collections.unmodifiableMap(new LinkedHashMap<>(manifest));
            cleanupRuns = List.copyOf(cleanupRuns);
        }
    }

    /** Untrusted scheduling hint; enqueue rechecks it under the existing source/head locks. */
    public record OrphanNamespace(UUID publicationId, UUID runId, UUID jobId) {
    }

    public record Point(UUID id, Map<String, Object> payload, float[] vector) {
        public Point {
            payload = Collections.unmodifiableMap(new LinkedHashMap<>(payload));
            vector = vector.clone();
        }

        @Override
        public float[] vector() {
            return vector.clone();
        }
    }

    public record CollectionInfo(String name, int dimension, String distance) {
    }

    public static final class Failure extends RuntimeException {
        private final String code;
        private final boolean permanent;

        public Failure(String code, boolean permanent) {
            super(code);
            this.code = code;
            this.permanent = permanent;
        }

        public String code() {
            return code;
        }

        public boolean permanent() {
            return permanent;
        }
    }

    public static Failure mismatch() {
        return new Failure("MANIFEST_MISMATCH", true);
    }
}
