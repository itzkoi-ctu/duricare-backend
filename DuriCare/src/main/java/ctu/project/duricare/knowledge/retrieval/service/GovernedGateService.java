package ctu.project.duricare.knowledge.retrieval.service;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.knowledge.publication.service.PublicationCanonical;
import ctu.project.duricare.knowledge.publication.service.PublicationJson;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence.RejectionReason;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeHit;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedEvidenceSchema;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedKnowledgeRepository;
import ctu.project.duricare.knowledge.retrieval.service.EvidenceDiagnostics.Phase;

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
        var phase = new AtomicReference<>(Phase.TRANSACTION);
        try {
            return tx.execute(status -> {
                if (evidence == null) {
                    return persistWithoutReferences(evidence, persistence, phase);
                }
                if (evidence.rejected()) {
                    EvidenceDiagnostics.rejected(evidence, Phase.ANSWER_ADMISSION,
                            RejectionReason.ALREADY_REJECTED, null);
                    throw new GovernedEvidence.Rejected();
                }
                if (!evidence.used()) {
                    return persistWithoutReferences(evidence, persistence, phase);
                }
                try {
                    phase.set(Phase.SCHEMA_CHECK);
                    schema.requireReady();
                    phase.set(Phase.REFERENCE_LOCK);
                    repo.lockHeads(evidence.references());
                    phase.set(Phase.REFERENCE_CHECK);
                    if (!repo.eligible(evidence.references())) {
                        evidence.noteRejection(RejectionReason.REFERENCE_NOT_ELIGIBLE);
                        throw new GovernedEvidence.Rejected();
                    }
                    phase.set(Phase.SNAPSHOT_CHECK);
                    if (!evidence.citationSnapshots().isEmpty() && !repo.snapshotsMatch(evidence)) {
                        evidence.noteRejection(RejectionReason.SNAPSHOT_MISMATCH);
                        throw new GovernedEvidence.Rejected();
                    }
                } catch (RuntimeException unavailable) {
                    RejectionReason reason = switch (phase.get()) {
                        case SCHEMA_CHECK -> RejectionReason.SCHEMA_CHECK_FAILED;
                        case REFERENCE_LOCK -> RejectionReason.REFERENCE_LOCK_FAILED;
                        case REFERENCE_CHECK -> RejectionReason.REFERENCE_CHECK_FAILED;
                        default -> RejectionReason.SNAPSHOT_CHECK_FAILED;
                    };
                    EvidenceDiagnostics.rejected(evidence, phase.get(), reason, unavailable);
                    throw new GovernedEvidence.Rejected();
                }
                phase.set(Phase.BUNDLE);
                String bundle;
                try {
                    bundle = PublicationJson.writeValueAsString(evidence.bundle(Instant.now()));
                } catch (RuntimeException unavailable) {
                    EvidenceDiagnostics.rejected(evidence, phase.get(), RejectionReason.BUNDLE_FAILED, unavailable);
                    throw unavailable;
                }
                phase.set(Phase.PERSISTENCE);
                T result;
                try {
                    result = persistence.apply(bundle);
                } catch (RuntimeException unavailable) {
                    EvidenceDiagnostics.rejected(evidence, phase.get(), RejectionReason.PERSISTENCE_FAILED,
                            unavailable);
                    throw unavailable;
                }
                phase.set(Phase.TRANSACTION);
                return result;
            });
        } catch (DataAccessException | TransactionException unavailable) {
            EvidenceDiagnostics.rejected(evidence, phase.get(), RejectionReason.TRANSACTION_FAILED, unavailable);
            if (evidence != null) {
                evidence.discard();
            }
            throw new GovernedEvidence.Rejected();
        }
    }

    private <T> T persistWithoutReferences(GovernedEvidence evidence, Function<String, T> persistence,
            AtomicReference<Phase> phase) {
        phase.set(Phase.PERSISTENCE);
        try {
            T result = persistence.apply(null);
            phase.set(Phase.TRANSACTION);
            return result;
        } catch (RuntimeException unavailable) {
            EvidenceDiagnostics.rejected(evidence, phase.get(), RejectionReason.PERSISTENCE_FAILED, unavailable);
            throw unavailable;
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
                EvidenceDiagnostics.rejected(evidence, Phase.ANSWER_ADMISSION,
                        RejectionReason.ANSWER_ADMISSION_FAILED, unavailable);
                throw new GovernedEvidence.Rejected();
            }
        });
    }
}
