package ctu.project.duricare.care.planning.ai.service;

import java.sql.SQLException;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.TransactionTimedOutException;

import static org.assertj.core.api.Assertions.assertThat;

class CareAiTransactionDiagnosticsTest {
    @Test
    void wrappedTimeoutLogsOnlySafePhaseAndSqlState() {
        var log = (Logger) LoggerFactory.getLogger(CareAiTransactionDiagnostics.class);
        var sink = new ListAppender<ILoggingEvent>();
        sink.start();
        log.addAppender(sink);
        try {
            var error = new DataAccessResourceFailureException("PRIVATE SQL AND PARAMETERS",
                    new SQLException("PRIVATE PROVIDER TEXT", "57014"));
            CareAiTransactionDiagnostics.record(CareAiTransactionDiagnostics.Phase.FINAL_EVIDENCE_ADMISSION, error);
            assertThat(sink.list).hasSize(1);
            assertThat(sink.list.get(0).getFormattedMessage())
                    .contains("FINAL_EVIDENCE_ADMISSION", "TIMEOUT_OR_CANCEL", "57014")
                    .doesNotContain("PRIVATE", "SQL AND PARAMETERS", "PROVIDER TEXT");
            assertThat(sink.list.get(0).getThrowableProxy()).isNull();
        } finally {
            log.detachAppender(sink);
            sink.stop();
        }
    }

    @Test
    void invalidStateAndCyclicCausesRemainBoundedAndPrivate() {
        var invalid = new SQLException("PRIVATE", "private\nstate");
        assertThat(CareAiTransactionDiagnostics.classify(invalid).sqlState()).isEqualTo("UNAVAILABLE");
        var first = new IllegalStateException("PRIVATE");
        var second = new IllegalStateException("PRIVATE", first);
        first.initCause(second);
        assertThat(CareAiTransactionDiagnostics.classify(first).category())
                .isEqualTo(CareAiTransactionDiagnostics.Category.TRANSACTION);
    }

    @Test
    void transactionDeadlineWithoutDriverStateIsStillRecognizedAsTimeout() {
        var result = CareAiTransactionDiagnostics.classify(new TransactionTimedOutException("PRIVATE"));
        assertThat(result.category()).isEqualTo(CareAiTransactionDiagnostics.Category.TIMEOUT_OR_CANCEL);
        assertThat(result.sqlState()).isEqualTo("UNAVAILABLE");
    }

    @Test
    void databaseAndConcurrentFailureCategoriesStayDistinct() {
        assertThat(CareAiTransactionDiagnostics.classify(new SQLException("PRIVATE", "40001")).category())
                .isEqualTo(CareAiTransactionDiagnostics.Category.CONCURRENCY);
        assertThat(CareAiTransactionDiagnostics.classify(new SQLException("PRIVATE", "23514")).category())
                .isEqualTo(CareAiTransactionDiagnostics.Category.DATABASE);
    }
}
