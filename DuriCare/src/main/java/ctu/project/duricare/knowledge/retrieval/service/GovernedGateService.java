package ctu.project.duricare.knowledge.retrieval.service;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.knowledge.publication.service.PublicationCanonical;
import ctu.project.duricare.knowledge.publication.service.PublicationJson;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeHit;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedEvidenceSchema;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedKnowledgeRepository;

/**
 * Gate A commits the selected snapshot; Gate B commits output + persistence together.
 */
@Service
public class GovernedGateService {
    private final GovernedKnowledgeRepository repo;
    private final GovernedEvidenceSchema schema;
    private final TransactionTemplate tx;

    public GovernedGateService(GovernedKnowledgeRepository repo, GovernedEvidenceSchema schema,
            PlatformTransactionManager manager) {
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
                if (evidence == null) {
                    return persistence.apply(null);
                }
                if (evidence.rejected()) {
                    throw new GovernedEvidence.Rejected();
                }
                if (!evidence.used()) {
                    return persistence.apply(null);
                }
                try {
                    schema.requireReady();
                    repo.lockHeads(evidence.references());
                    if (!repo.eligible(evidence.references())) {
                        throw new GovernedEvidence.Rejected();
                    }
                    if (!evidence.citationSnapshots().isEmpty() && !repo.snapshotsMatch(evidence)) {
                        throw new GovernedEvidence.Rejected();
                    }
                } catch (RuntimeException unavailable) {
                    throw new GovernedEvidence.Rejected();
                }
                String bundle = PublicationJson.writeValueAsString(evidence.bundle(Instant.now()));
                return persistence.apply(bundle);
            });
        } catch (DataAccessException | TransactionException unavailable) {
            if (evidence != null) {
                evidence.discard();
            }
            throw new GovernedEvidence.Rejected();
        }
    }

    public String admitAnswer(GovernedEvidence evidence, String answer) {
        if (evidence == null || !evidence.used()) {
            return answer;
        }
        return admit(evidence, bundle -> {
            try {
                return answer + repo.citations(evidence.references());
            } catch (RuntimeException unavailable) {
                throw new GovernedEvidence.Rejected();
            }
        });
    }
}
