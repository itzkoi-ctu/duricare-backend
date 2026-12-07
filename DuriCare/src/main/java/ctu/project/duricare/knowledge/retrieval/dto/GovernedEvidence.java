package ctu.project.duricare.knowledge.retrieval.dto;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Trusted request-local object passed through ToolContext, never through model arguments.
 */
public final class GovernedEvidence {
    public static final String CONTEXT_KEY = "duricare.governedEvidence";
    public static final String GATE_VERSION = "DURI-GOV-GATE-1";
    public static final String REFUSAL = "Nguồn tri thức đã thay đổi hoặc chưa thể xác minh. Vui lòng hỏi lại.";
    public enum RejectionReason {
        UNSPECIFIED, PROVENANCE_CONFLICT, SNAPSHOT_REFERENCE_MISMATCH, SNAPSHOT_CONFLICT,
        REFERENCE_LIMIT, TOOL_ROUND_LIMIT, SNAPSHOT_COVERAGE_MISMATCH,
        MISSING_CURRENT_RETRIEVAL, UNSUPPORTED_CITATION, ALREADY_REJECTED,
        DISPATCH_VALIDATION_FAILED, REFERENCE_NOT_ELIGIBLE, SNAPSHOT_MISMATCH,
        SCHEMA_CHECK_FAILED, REFERENCE_LOCK_FAILED, REFERENCE_CHECK_FAILED,
        SNAPSHOT_CHECK_FAILED, BUNDLE_FAILED, PERSISTENCE_FAILED, TRANSACTION_FAILED,
        ANSWER_ADMISSION_FAILED
    }

    private final String requestId;
    private RejectionReason rejectionReason = RejectionReason.UNSPECIFIED;

    public GovernedEvidence() {
        this(UUID.randomUUID().toString());
    }

    public GovernedEvidence(String requestId) {
        // Request correlation comes from Java, never from model/tool parameters.
        this.requestId = requestId != null
                && requestId.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
                        ? requestId : "untracked";
    }

    public String requestId() {
        return requestId;
    }

    public synchronized void noteRejection(RejectionReason reason) {
        if (rejectionReason == RejectionReason.UNSPECIFIED && reason != null) {
            rejectionReason = reason;
        }
    }

    public synchronized RejectionReason rejectionReason() {
        return rejectionReason;
    }

    private final Map<String, KnowledgeProvenance> references = new LinkedHashMap<>();
    private final Map<String, KnowledgeHit> selected = new LinkedHashMap<>();
    private final Map<String, KnowledgeCitationSnapshot> citationSnapshots = new LinkedHashMap<>();
    private boolean rejected;
    private int toolRounds;
    private final List<Diagnostic> diagnostics = new ArrayList<>();

    public record Diagnostic(String status, int distinctPoints, int rejected, String scope) {
    }

    public synchronized void diagnostic(Diagnostic value) {
        if (diagnostics.size() < 8) {
            diagnostics.add(value);
        }
    }

    public synchronized List<Diagnostic> diagnostics() {
        return List.copyOf(diagnostics);
    }

    public synchronized void accept(List<KnowledgeHit> hits) {
        if (rejected) {
            throw new Rejected();
        }
        for (var h : hits) {
            if (h.provenance() != null) {
                var p = h.provenance();
                String key = p.publicationId() + ":" + p.indexRunId() + ":" + p.chunkId();
                var old = references.putIfAbsent(key, p);
                if (old != null && !old.equals(p)) {
                    reject(RejectionReason.PROVENANCE_CONFLICT);
                }
                selected.putIfAbsent(key, h);
                if (h.citationSnapshot() != null) {
                    if (!p.equals(h.citationSnapshot().reference())) {
                        reject(RejectionReason.SNAPSHOT_REFERENCE_MISMATCH);
                    }
                    var previous = citationSnapshots.putIfAbsent(key, h.citationSnapshot());
                    if (previous != null && !previous.equals(h.citationSnapshot())) {
                        reject(RejectionReason.SNAPSHOT_CONFLICT);
                    }
                }
            }
        }
        if (references.size() > 64) {
            reject(RejectionReason.REFERENCE_LIMIT);
        }
    }

    public synchronized void toolRound() {
        toolRound(8);
    }

    public synchronized void toolRound(int max) {
        if (max < 1 || max > 8 || ++toolRounds > max) {
            reject(RejectionReason.TOOL_ROUND_LIMIT);
        }
    }

    public synchronized void discard() {
        rejected = true;
    }

    public synchronized void reject() {
        reject(RejectionReason.UNSPECIFIED);
    }

    public synchronized void reject(RejectionReason reason) {
        noteRejection(reason);
        rejected = true;
        throw new Rejected();
    }

    public synchronized boolean rejected() {
        return rejected;
    }

    public synchronized boolean used() {
        return !references.isEmpty();
    }

    public synchronized List<KnowledgeProvenance> references() {
        return List.copyOf(references.values());
    }

    public synchronized List<KnowledgeHit> selected() {
        return List.copyOf(selected.values());
    }

    public synchronized Map<String, Object> bundle(Instant admittedAt) {
        if (rejected) {
            throw new Rejected();
        }
        if (!citationSnapshots.isEmpty()) {
            if (citationSnapshots.size() != references.size()) {
                reject(RejectionReason.SNAPSHOT_COVERAGE_MISMATCH);
            }
            KnowledgeCitations.project(citationSnapshots(), new UUID(0, 0), Long.MAX_VALUE);
            return Map.of("schemaVersion", 2, "gateVersion", GATE_VERSION, "admittedAt", admittedAt.toString(),
                    "references", references(), "citationSnapshots", citationSnapshots());
        }
        return Map.of("schemaVersion", 1, "gateVersion", GATE_VERSION, "admittedAt", admittedAt.toString(),
                "references", references());
    }

    public synchronized List<KnowledgeCitationSnapshot> citationSnapshots() {
        return List.copyOf(citationSnapshots.values());
    }

    public static final class Rejected extends RuntimeException {
        public Rejected() {
            super("Governed evidence could not be admitted");
        }
    }
}
