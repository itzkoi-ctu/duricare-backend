package ctu.project.duricare.knowledge.retrieval.service;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;

import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence.RejectionReason;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeHit;
import ctu.project.duricare.knowledge.retrieval.service.EvidenceDiagnostics.Phase;

import static org.assertj.core.api.Assertions.assertThat;

class EvidenceDiagnosticsTest {
    private final Logger logger = (Logger) LoggerFactory.getLogger(EvidenceDiagnostics.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    @BeforeEach
    void capture() {
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void detach() {
        logger.detachAppender(appender);
        appender.stop();
    }

    @Test
    void logsOnlyAllowlistedFieldsAndSqlStateWithoutCauseMessagesOrStackTrace() {
        String requestId = UUID.randomUUID().toString();
        var evidence = new GovernedEvidence(requestId);
        var sql = new SQLException("SECRET_SQL_TOKEN raw query and owner email", "42501");
        var failure = new DataAccessResourceFailureException("SECRET_JDBC_URL", sql);

        EvidenceDiagnostics.rejected(evidence, Phase.PERSISTENCE, RejectionReason.PERSISTENCE_FAILED, failure);

        assertThat(appender.list).hasSize(1);
        var event = appender.list.get(0);
        assertThat(event.getFormattedMessage()).contains("requestId=" + requestId,
                "phase=PERSISTENCE", "reason=PERSISTENCE_FAILED", "failureKind=DATA_ACCESS", "sqlState=42501")
                .doesNotContain("SECRET", "raw query", "owner email");
        assertThat(event.getThrowableProxy()).isNull();
    }

    @Test
    void invalidRequestIdAndSqlStateCannotInjectLogContent() {
        var evidence = new GovernedEvidence("SECRET_EMAIL\nforged_event=true");
        EvidenceDiagnostics.rejected(evidence, Phase.SCHEMA_CHECK, RejectionReason.SCHEMA_CHECK_FAILED,
                new IllegalStateException("SECRET_MESSAGE", new SQLException("SECRET_SQL", "bad\nstate")));
        assertThat(appender.list.get(0).getFormattedMessage()).contains("requestId=untracked", "sqlState=NONE")
                .doesNotContain("SECRET", "forged_event", "bad\nstate");
    }

    @Test
    void preservesFirstSpecificReasonAcrossConversationAndTransactionWrappers() {
        var evidence = new GovernedEvidence();
        EvidenceDiagnostics.rejected(evidence, Phase.REFERENCE_CHECK, RejectionReason.REFERENCE_NOT_ELIGIBLE, null);
        EvidenceDiagnostics.rejected(evidence, Phase.CONVERSATION, RejectionReason.TRANSACTION_FAILED,
                new GovernedEvidence.Rejected());
        assertThat(evidence.rejectionReason()).isEqualTo(RejectionReason.REFERENCE_NOT_ELIGIBLE);
        assertThat(appender.list).allSatisfy(event -> assertThat(event.getFormattedMessage())
                .contains("reason=REFERENCE_NOT_ELIGIBLE"));
    }

    @Test
    void diagnosticMetadataNeverEntersPersistedBundle() {
        var evidence = new GovernedEvidence();
        evidence.noteRejection(RejectionReason.SNAPSHOT_MISMATCH);
        var bundle = evidence.bundle(java.time.Instant.EPOCH);
        assertThat(bundle).doesNotContainKeys("requestId", "rejectionReason", "diagnosticReason");
        assertThat(evidence.rejected()).isFalse();
    }

    @Test
    void retrievalCountsUnknownLegacySeparatelyWithoutLoggingSourceOrContent() {
        var evidence = new GovernedEvidence();
        var unknown = new KnowledgeHit("SECRET_ID", "SECRET_EXCERPT", "SECRET_TITLE",
                KnowledgeEntry.Tier.UNKNOWN, null, .9, 0, .9);
        EvidenceDiagnostics.retrieved(evidence, List.of(unknown));
        assertThat(appender.list.get(0).getFormattedMessage())
                .contains("hits=1", "governedHits=0", "legacyHits=1", "unknownTierHits=1")
                .doesNotContain("SECRET");
    }
}
