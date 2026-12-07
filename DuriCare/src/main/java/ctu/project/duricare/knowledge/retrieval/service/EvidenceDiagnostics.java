package ctu.project.duricare.knowledge.retrieval.service;

import java.sql.SQLException;
import java.util.List;
import java.util.Set;

import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;

import ctu.project.duricare.knowledge.governance.exception.GovernanceException;
import ctu.project.duricare.knowledge.publication.exception.PublicationException;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence.RejectionReason;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeHit;

/** Fixed diagnostic fields only: never log exception messages, model text or evidence content. */
@Slf4j
public final class EvidenceDiagnostics {
    public enum Phase {
        MODEL_DISPATCH, ANSWER_GROUNDING, ANSWER_ADMISSION, SCHEMA_CHECK, REFERENCE_LOCK,
        REFERENCE_CHECK, SNAPSHOT_CHECK, BUNDLE, PERSISTENCE, TRANSACTION, CONVERSATION
    }

    public enum RetrievalPhase {
        GOVERNED_SEARCH, CANDIDATE_VALIDATION, SELECTION_ADMISSION
    }

    private static final Set<String> FAILURE_TYPES = Set.of(
            "IllegalArgumentException", "IllegalStateException", "NullPointerException", "ClassCastException",
            "TimeoutException", "SQLTimeoutException", "QueryTimeoutException", "TransactionTimedOutException",
            "CannotGetJdbcConnectionException", "CannotCreateTransactionException", "TransactionSystemException",
            "DataAccessResourceFailureException", "BadSqlGrammarException", "PermissionDeniedDataAccessException",
            "PublicationException", "GovernanceException", "Rejected", "StatusRuntimeException",
            "ExecutionException", "CompletionException");
    private static final Set<String> DOMAIN_CODES = Set.of(
            "publication_schema_not_ready", "origin_schema_not_ready", "origin_context_unavailable");

    private EvidenceDiagnostics() {
    }

    public static void rejected(GovernedEvidence evidence, Phase phase, RejectionReason reason,
            Throwable failure) {
        if (evidence != null) {
            evidence.noteRejection(reason);
        }
        RejectionReason recorded = evidence == null ? reason : evidence.rejectionReason();
        log.warn("Agent evidence rejected requestId={} phase={} reason={} failureKind={} sqlState={} references={}",
                evidence == null ? "untracked" : evidence.requestId(), phase, recorded, failureKind(failure),
                sqlState(failure), evidence == null ? 0 : evidence.references().size());
    }

    public static void retrieved(GovernedEvidence evidence, List<KnowledgeHit> hits) {
        long governed = hits.stream().filter(hit -> hit.provenance() != null).count();
        long unknown = hits.stream().filter(hit -> hit.tier() == KnowledgeEntry.Tier.UNKNOWN).count();
        log.info("Agent evidence retrieved requestId={} hits={} governedHits={} legacyHits={} unknownTierHits={}",
                evidence.requestId(), hits.size(), governed, hits.size() - governed, unknown);
    }

    public static void retrievalUnavailable(GovernedEvidence evidence, RetrievalPhase phase,
            Throwable failure, int round, int distinctPoints, long phaseElapsedMs) {
        // This event describes fallback, not collector rejection. Do not discard evidence or set a refusal reason.
        String type = failure == null ? "NONE" : failure.getClass().getSimpleName();
        type = FAILURE_TYPES.contains(type) ? type : "OTHER";
        String domainCode = failure instanceof PublicationException publication ? publication.code()
                : failure instanceof GovernanceException governance ? governance.getCode() : "NONE";
        domainCode = domainCode != null && DOMAIN_CODES.contains(domainCode) ? domainCode : "NONE";
        log.warn("Governed retrieval unavailable requestId={} phase={} failureKind={} failureType={} "
                        + "domainCode={} sqlState={} round={} distinctPoints={} phaseElapsedMs={} "
                        + "rejectedCountReliable=false fallback=LEGACY_ONLY",
                evidence == null ? "untracked" : evidence.requestId(), phase, failureKind(failure), type,
                domainCode, sqlState(failure), round, distinctPoints, phaseElapsedMs);
    }

    private static String failureKind(Throwable failure) {
        if (failure == null) {
            return "NONE";
        }
        if (failure instanceof DataAccessException) {
            return "DATA_ACCESS";
        }
        if (failure instanceof TransactionException) {
            return "TRANSACTION";
        }
        if (failure instanceof GovernedEvidence.Rejected) {
            return "EVIDENCE_REJECTED";
        }
        return "RUNTIME";
    }

    private static String sqlState(Throwable failure) {
        Throwable current = failure;
        for (int depth = 0; current != null && depth < 8; depth++) {
            if (current instanceof SQLException sql && sql.getSQLState() != null
                    && sql.getSQLState().matches("[0-9A-Z]{5}")) {
                return sql.getSQLState();
            }
            current = current.getCause();
        }
        return "NONE";
    }
}
