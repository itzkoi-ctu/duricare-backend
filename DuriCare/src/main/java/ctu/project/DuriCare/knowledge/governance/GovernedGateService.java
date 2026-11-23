package ctu.project.DuriCare.knowledge.governance;

import ctu.project.DuriCare.agent.knowledge.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;

/**
 * Gate A commits the selected snapshot; Gate B commits output + persistence together.
 */
@Service
public class GovernedGateService {
    private final GovernedKnowledgeRepository repo;
    private final GovernedEvidenceSchema schema;
    private final TransactionTemplate tx;

    public GovernedGateService(GovernedKnowledgeRepository repo, GovernedEvidenceSchema schema, PlatformTransactionManager manager) {
        this.repo = repo;
        this.schema = schema;
        tx = new TransactionTemplate(manager);
        tx.setTimeout(10);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public List<KnowledgeHit> acceptSelected(List<KnowledgeHit> selected) {
        return tx.execute(status -> {
            schema.requireReady();
            var refs = selected.stream().map(KnowledgeHit::provenance).filter(Objects::nonNull).toList();
            repo.lockHeads(refs);
            // Refuse stale selected rows individually, allowing the bounded retrieval refill.
            var valid = repo.validReferences(refs);
            return selected.stream().filter(h -> h.provenance() == null || valid.contains(h.provenance())).toList();
        });
    }

    public <T> T admit(GovernedEvidence evidence, Function<String, T> persistence) {
        // Do not catch failures from the persistence callback: SQL/audit failure must
        // roll back the entire output transaction and propagate, never invoke twice.
        try {
            return tx.execute(status -> {
                if (evidence == null) return persistence.apply(null);
                if (evidence.rejected()) throw new GovernedEvidence.Rejected();
                if (!evidence.used()) return persistence.apply(null);
                try {
                    schema.requireReady();
                    repo.lockHeads(evidence.references());
                    if (!repo.eligible(evidence.references())) throw new GovernedEvidence.Rejected();
                    if (!evidence.citationSnapshots().isEmpty() && !repo.snapshotsMatch(evidence)) throw new GovernedEvidence.Rejected();
                } catch (RuntimeException unavailable) {
                    throw new GovernedEvidence.Rejected();
                }
                String bundle = PublicationCanonical.JSON.writeValueAsString(evidence.bundle(Instant.now()));
                return persistence.apply(bundle);
            });
        } catch (org.springframework.dao.DataAccessException |
                 org.springframework.transaction.TransactionException unavailable) {
            if (evidence != null) evidence.discard();
            throw new GovernedEvidence.Rejected();
        }
    }

    public String admitAnswer(GovernedEvidence evidence, String answer) {
        if (evidence == null || !evidence.used()) return answer;
        return admit(evidence, bundle -> {
            try {
                return answer + repo.citations(evidence.references());
            } catch (RuntimeException unavailable) {
                throw new GovernedEvidence.Rejected();
            }
        });
    }
}
