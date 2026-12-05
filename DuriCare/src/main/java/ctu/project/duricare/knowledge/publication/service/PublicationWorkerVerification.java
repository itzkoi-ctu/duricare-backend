package ctu.project.duricare.knowledge.publication.service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import static ctu.project.duricare.knowledge.publication.dto.PublicationWork.Lease;
import static ctu.project.duricare.knowledge.publication.dto.PublicationWork.Point;
import static ctu.project.duricare.knowledge.publication.dto.PublicationWork.mismatch;
import static ctu.project.duricare.knowledge.publication.service.PublicationCanonical.encode;
import static ctu.project.duricare.knowledge.publication.service.PublicationCanonical.hash;
import static ctu.project.duricare.knowledge.publication.service.PublicationCanonical.object;

/**
 * Exact allowlist, independent point identity and full readback verification.
 */
public final class PublicationWorkerVerification {
    public static final Set<String> PAYLOAD_KEYS = Set.of("publicationId", "indexRunId", "generation", "sourceId",
            "revisionId", "revisionNumber", "sourceTitle", "sourceUrl", "tier", "tierPolicyVersion", "chunkId",
            "position", "chunkTitle", "topic", "stage", "content", "locator", "manifestHash", "chunkHash",
            "contentHash", "fingerprintHash");

    private PublicationWorkerVerification() {
    }

    public static UUID pointId(UUID publication, UUID run, UUID chunk) {
        return UUID.nameUUIDFromBytes(
                ("duricare:govpub:v1:" + publication + ":" + run + ":" + chunk).getBytes(StandardCharsets.UTF_8));
    }

    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> chunks(Lease lease) {
        Object value = lease.manifest().get("chunks");
        if (!(value instanceof List<?> list) || list.isEmpty() || list.size() > 20) {
            throw mismatch();
        }
        var result = new ArrayList<Map<String, Object>>();
        var ids = new HashSet<UUID>();
        for (int i = 0; i < list.size(); i++) {
            var c = (Map<String, Object>) list.get(i);
            UUID id = UUID.fromString(c.get("chunkId").toString());
            if (!ids.add(id) || !(c.get("position") instanceof Number n) || n.intValue() != i) {
                throw mismatch();
            }
            result.add(object("chunkId", id.toString(), "position", i, "chunkTitle", c.get("chunkTitle"), "topic",
                    c.get("topic"), "stage", c.get("stage"), "content", c.get("content"), "locator", c.get("locator")));
        }
        return result;
    }

    public static void vector(float[] v, int dimension) {
        if (v == null || v.length != dimension) {
            throw mismatch();
        }
        for (float x : v) {
            if (!Float.isFinite(x)) {
                throw mismatch();
            }
        }
    }

    public static Point point(Lease l, Map<String, Object> c, float[] vector) {
        vector(vector, l.fingerprint().dimension());
        var m = l.manifest();
        var chunk = UUID.fromString(c.get("chunkId").toString());
        return new Point(pointId(l.publicationId(), l.runId(), chunk),
                payload(l.publicationId(), l.runId(), l.generation(), m, c, l.manifestHash(), l.fingerprintHash()),
                vector);
    }

    public static Map<String, Object> payload(UUID publication, UUID run, long generation, Map<String, Object> m,
            Map<String, Object> c, String manifestHash, String fingerprintHash) {
        var payload = object("publicationId", publication.toString(), "indexRunId", run.toString(), "generation",
                generation, "sourceId", m.get("sourceId"), "revisionId", m.get("revisionId"), "revisionNumber",
                m.get("revisionNumber"), "sourceTitle", m.get("sourceTitle"), "sourceUrl", m.get("sourceUrl"), "tier",
                m.get("assessedTier"), "tierPolicyVersion", m.get("tierPolicyVersion"), "chunkId", c.get("chunkId"),
                "position", c.get("position"), "chunkTitle", c.get("chunkTitle"), "topic", c.get("topic"), "stage",
                c.get("stage"), "content", c.get("content"), "locator", c.get("locator"), "manifestHash", manifestHash,
                "chunkHash", hash(encode(c)), "contentHash", hash((String) c.get("content")), "fingerprintHash",
                fingerprintHash);
        // Generation belongs to the publication row, not the hashed retrieval manifest.
        if (!(payload.get("generation") instanceof Number n) || n.longValue() < 1) {
            throw mismatch();
        }
        return payload;
    }

    public static boolean equivalent(Object a, Object b) {
        if ((a instanceof Long || a instanceof Integer) && (b instanceof Long || b instanceof Integer)) {
            return ((Number) a).longValue() == ((Number) b).longValue();
        }
        if (a instanceof Map<?, ?> x && b instanceof Map<?, ?> y) {
            return x.keySet().equals(y.keySet()) && x.keySet().stream().allMatch(k -> equivalent(x.get(k), y.get(k)));
        }
        return Objects.equals(a, b);
    }

    public static Map<String, Object> verify(Lease lease, List<Point> expected, List<Point> actual,
            long namespaceCount) {
        if (actual == null || actual.size() != expected.size() || namespaceCount != expected.size()) {
            throw mismatch();
        }
        var found = new HashMap<UUID, Point>();
        for (var p : actual) {
            if (p == null || found.put(p.id(), p) != null) {
                throw mismatch();
            }
        }
        var proofs = new ArrayList<Map<String, Object>>();
        for (var p : expected) {
            var q = found.get(p.id());
            if (q == null || !equivalent(p.payload(), q.payload())) {
                throw mismatch();
            }
            vector(q.vector(), lease.fingerprint().dimension());
            proofs.add(object("pointId", p.id(), "chunkId", p.payload().get("chunkId"), "chunkHash",
                    p.payload().get("chunkHash"), "contentHash", p.payload().get("contentHash")));
        }
        return object("kind", "INDEX", "publicationId", lease.publicationId(), "jobId", lease.jobId(), "runId",
                lease.runId(), "fence", lease.fence(), "manifestHash", lease.manifestHash(), "fingerprintHash",
                lease.fingerprintHash(), "points", proofs);
    }

    public static Map<String, Object> cleanupReceipt(Lease l, boolean absent) {
        return object("kind", "CLEANUP", "publicationId", l.publicationId(), "jobId", l.jobId(), "runId", l.runId(),
                "fence", l.fence(), "targetIndexRunIds", l.cleanupRuns(), "absent", absent);
    }
}
