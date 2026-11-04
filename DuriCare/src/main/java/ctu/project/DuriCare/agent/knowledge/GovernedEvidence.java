package ctu.project.DuriCare.agent.knowledge;

import java.time.Instant;
import java.util.*;

/**
 * Trusted request-local object passed through ToolContext, never through model arguments.
 */
public final class GovernedEvidence {
    public static final String CONTEXT_KEY = "duricare.governedEvidence";
    public static final String GATE_VERSION = "DURI-GOV-GATE-1";
    public static final String REFUSAL = "Nguồn tri thức đã thay đổi hoặc chưa thể xác minh. Vui lòng hỏi lại.";
    private final Map<String, KnowledgeProvenance> references = new LinkedHashMap<>();
    private final Map<String, KnowledgeHit> selected = new LinkedHashMap<>();
    private boolean rejected;
    private int toolRounds;
    private final List<Diagnostic> diagnostics = new ArrayList<>();

    public record Diagnostic(String status, int distinctPoints, int rejected, String scope) {
    }

    public synchronized void diagnostic(Diagnostic value) {
        if (diagnostics.size() < 8) diagnostics.add(value);
    }

    public synchronized List<Diagnostic> diagnostics() {
        return List.copyOf(diagnostics);
    }

    public synchronized void accept(List<KnowledgeHit> hits) {
        if (rejected) throw new Rejected();
        for (var h : hits)
            if (h.provenance() != null) {
                var p = h.provenance();
                String key = p.publicationId() + ":" + p.indexRunId() + ":" + p.chunkId();
                var old = references.putIfAbsent(key, p);
                if (old != null && !old.equals(p)) reject();
                selected.putIfAbsent(key, h);
            }
        if (references.size() > 64) reject();
    }

    public synchronized void toolRound() {
        toolRound(8);
    }

    public synchronized void toolRound(int max) {
        if (max < 1 || max > 8 || ++toolRounds > max) reject();
    }

    public synchronized void discard() {
        rejected = true;
    }

    public synchronized void reject() {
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
        if (rejected) throw new Rejected();
        return Map.of("schemaVersion", 1, "gateVersion", GATE_VERSION, "admittedAt", admittedAt.toString(), "references", references());
    }

    public static final class Rejected extends RuntimeException {
        public Rejected() {
            super("Governed evidence could not be admitted");
        }
    }
}
