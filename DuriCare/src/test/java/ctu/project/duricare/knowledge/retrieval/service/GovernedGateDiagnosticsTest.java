package ctu.project.duricare.knowledge.retrieval.service;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.SimpleTransactionStatus;

import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence.RejectionReason;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeCitationSnapshot;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeHit;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeProvenance;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedEvidenceSchema;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedKnowledgeRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Real TransactionTemplate with controlled manager/repository failures; no live database. */
class GovernedGateDiagnosticsTest {
    private final GovernedKnowledgeRepository repo = mock(GovernedKnowledgeRepository.class);
    private final GovernedEvidenceSchema schema = mock(GovernedEvidenceSchema.class);
    private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    private final GovernedGateService gate = new GovernedGateService(repo, schema, manager);
    private final GovernedEvidence evidence = new GovernedEvidence();
    private final Logger logger = (Logger) LoggerFactory.getLogger(EvidenceDiagnostics.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
    private final AtomicInteger persisted = new AtomicInteger();

    @BeforeEach
    void setup() {
        appender.start();
        logger.addAppender(appender);
        when(manager.getTransaction(any(TransactionDefinition.class))).thenReturn(new SimpleTransactionStatus());
        when(repo.eligible(any())).thenReturn(true);
        when(repo.snapshotsMatch(any())).thenReturn(true);
        var ref = new KnowledgeProvenance("GOVERNED", UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), 1, UUID.randomUUID(), "TEST locator", "a".repeat(64), "b".repeat(64), "DURI-1B-v1");
        var snapshot = new KnowledgeCitationSnapshot(ref, "TEST title", "A", null, null, "UNDETERMINED",
                "UNKNOWN", null, "LEGACY_UNDETERMINED", null);
        evidence.accept(List.of(new KnowledgeHit(ref.hitId(), "TEST content", "TEST title", KnowledgeEntry.Tier.A,
                null, .9, 1, .9, ref, snapshot)));
    }

    @AfterEach
    void detach() {
        logger.detachAppender(appender);
        appender.stop();
    }

    private Function<String, String> persistence() {
        return bundle -> {
            persisted.incrementAndGet();
            return "TEST saved";
        };
    }

    private void contains(String phase, RejectionReason reason) {
        assertThat(appender.list).anySatisfy(event -> assertThat(event.getFormattedMessage())
                .contains("requestId=" + evidence.requestId(), "phase=" + phase, "reason=" + reason));
        assertThat(evidence.rejectionReason()).isEqualTo(reason);
    }

    @Test
    void successPreservesResultAndCommitsExactlyOnceWithoutRejectionLogs() {
        assertThat(gate.admit(evidence, persistence())).isEqualTo("TEST saved");
        assertThat(persisted.get()).isEqualTo(1);
        verify(manager).commit(any(TransactionStatus.class));
        verify(manager, never()).rollback(any(TransactionStatus.class));
        assertThat(appender.list).isEmpty();
        assertThat(evidence.rejectionReason()).isEqualTo(RejectionReason.UNSPECIFIED);
    }

    @Test
    void staleReferenceHasSpecificReasonAndDoesNotPersist() {
        when(repo.eligible(any())).thenReturn(false);
        assertThatThrownBy(() -> gate.admit(evidence, persistence())).isInstanceOf(GovernedEvidence.Rejected.class);
        contains("REFERENCE_CHECK", RejectionReason.REFERENCE_NOT_ELIGIBLE);
        assertThat(persisted.get()).isZero();
        verify(manager).rollback(any(TransactionStatus.class));
    }

    @Test
    void snapshotMismatchIsDistinctFromStaleReference() {
        when(repo.snapshotsMatch(any())).thenReturn(false);
        assertThatThrownBy(() -> gate.admit(evidence, persistence())).isInstanceOf(GovernedEvidence.Rejected.class);
        contains("SNAPSHOT_CHECK", RejectionReason.SNAPSHOT_MISMATCH);
        assertThat(persisted.get()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"SCHEMA_CHECK", "REFERENCE_LOCK", "REFERENCE_CHECK", "SNAPSHOT_CHECK"})
    void readFailuresReportTheirExactStageWithoutPersisting(String stage) {
        var failure = new DataAccessResourceFailureException("SECRET database details",
                new SQLException("SECRET sql", "55P03"));
        switch (stage) {
            case "SCHEMA_CHECK" -> doThrow(failure).when(schema).requireReady();
            case "REFERENCE_LOCK" -> doThrow(failure).when(repo).lockHeads(any());
            case "REFERENCE_CHECK" -> when(repo.eligible(any())).thenThrow(failure);
            default -> when(repo.snapshotsMatch(any())).thenThrow(failure);
        }
        assertThatThrownBy(() -> gate.admit(evidence, persistence())).isInstanceOf(GovernedEvidence.Rejected.class);
        contains(stage, RejectionReason.valueOf(stage + "_FAILED"));
        assertThat(appender.list).anySatisfy(event -> assertThat(event.getFormattedMessage())
                .contains("sqlState=55P03").doesNotContain("SECRET"));
        assertThat(persisted.get()).isZero();
    }

    @Test
    void bundleFailureRemainsRejectedWithoutInvokingPersistence() {
        var ref = new KnowledgeProvenance("GOVERNED", UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), 1, UUID.randomUUID(), "TEST", "a".repeat(64), "b".repeat(64), "DURI-1B-v1");
        evidence.accept(List.of(new KnowledgeHit(ref.hitId(), "TEST", "TEST", KnowledgeEntry.Tier.A,
                null, .9, 1, .9, ref)));
        assertThatThrownBy(() -> gate.admit(evidence, persistence())).isInstanceOf(GovernedEvidence.Rejected.class);
        contains("BUNDLE", RejectionReason.SNAPSHOT_COVERAGE_MISMATCH);
        assertThat(persisted.get()).isZero();
    }

    @Test
    void sqlPersistenceFailureRollsBackAndIsNeverRetried() {
        assertThatThrownBy(() -> gate.admit(evidence, bundle -> {
            persisted.incrementAndGet();
            throw new DataAccessResourceFailureException("SECRET", new SQLException("SECRET", "42501"));
        })).isInstanceOf(GovernedEvidence.Rejected.class);
        contains("PERSISTENCE", RejectionReason.PERSISTENCE_FAILED);
        assertThat(persisted.get()).isEqualTo(1);
        verify(manager).rollback(any(TransactionStatus.class));
        verify(manager, never()).commit(any(TransactionStatus.class));
        assertThat(evidence.rejected()).isTrue();
    }

    @Test
    void nonDatabasePersistenceFailureStillPropagatesSameExceptionOnce() {
        var failure = new IllegalArgumentException("SECRET callback failure");
        assertThatThrownBy(() -> gate.admit(evidence, bundle -> {
            persisted.incrementAndGet();
            throw failure;
        })).isSameAs(failure);
        contains("PERSISTENCE", RejectionReason.PERSISTENCE_FAILED);
        assertThat(persisted.get()).isEqualTo(1);
        verify(manager).rollback(any(TransactionStatus.class));
    }

    @Test
    void commitFailureIsDistinctFromPersistenceCallbackFailure() {
        doThrow(new TransactionSystemException("SECRET commit failure"))
                .when(manager).commit(any(TransactionStatus.class));
        assertThatThrownBy(() -> gate.admit(evidence, persistence())).isInstanceOf(GovernedEvidence.Rejected.class);
        contains("TRANSACTION", RejectionReason.TRANSACTION_FAILED);
        assertThat(persisted.get()).isEqualTo(1);
        verify(manager, times(1)).commit(any(TransactionStatus.class));
        assertThat(evidence.rejected()).isTrue();
    }

    @Test
    void previouslyRejectedCollectorRetainsItsOriginalGroundingReason() {
        evidence.noteRejection(RejectionReason.UNSUPPORTED_CITATION);
        evidence.discard();
        assertThatThrownBy(() -> gate.admit(evidence, persistence())).isInstanceOf(GovernedEvidence.Rejected.class);
        contains("ANSWER_ADMISSION", RejectionReason.UNSUPPORTED_CITATION);
        assertThat(persisted.get()).isZero();
    }

    @Test
    void legacyOnlyEvidenceStillPersistsWithoutSchemaOrGovernedReferenceCheck() {
        var legacy = new GovernedEvidence();
        assertThat(gate.admit(legacy, persistence())).isEqualTo("TEST saved");
        verify(schema, never()).requireReady();
        verify(repo, never()).eligible(any());
        assertThat(appender.list).isEmpty();
    }
}
