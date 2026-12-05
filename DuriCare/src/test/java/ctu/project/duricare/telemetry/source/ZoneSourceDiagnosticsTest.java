package ctu.project.duricare.telemetry.source;

import java.sql.SQLException;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.TransactionTimedOutException;

import ctu.project.duricare.telemetry.source.repository.ZoneSourceSqlDiagnostics;

import static org.assertj.core.api.Assertions.assertThat;

class ZoneSourceDiagnosticsTest {
    @ParameterizedTest
    @CsvSource({"23505,IDENTITY_CONFLICT", "23503,INTEGRITY_CONFLICT", "42501,SCHEMA_OR_PRIVILEGE",
            "55P03,LOCK_NOT_AVAILABLE", "57014,STATEMENT_CANCELLED", "40P01,DEADLOCK", "40001,SERIALIZATION_FAILURE",
            "08006,CONNECTION_FAILURE"})
    void sqlEvidenceIsAllowlistedAndContainsNoRawCauses(String state, String category) {
        var cause = new DataAccessResourceFailureException("TEST_SECRET_PASSWORD SQL parameters",
                new SQLException("TEST_TOKEN_BIND_VALUES", state));
        var event = capture(cause);
        assertThat(event.getFormattedMessage())
                .isEqualTo("ZONE_SOURCE_STORE_FAILURE category=" + category + " sqlState=" + state);
        assertThat(event.getThrowableProxy()).isNull();
        assertThat(event.getArgumentArray()).containsExactly(category, state);
    }
    @Test
    void unknownSqlStateCannotInjectLogContent() {
        var event = capture(new SQLException("TEST_SECRET", "08006\nTEST_TOKEN"));
        assertThat(event.getFormattedMessage())
                .isEqualTo("ZONE_SOURCE_STORE_FAILURE category=STORE_UNAVAILABLE sqlState=OTHER");
        assertThat(event.getThrowableProxy()).isNull();
    }
    @Test
    void deadlineCategoryDoesNotDependOnExceptionMessage() {
        var event = capture(new TransactionTimedOutException("TEST_SECRET"));
        assertThat(event.getFormattedMessage())
                .isEqualTo("ZONE_SOURCE_STORE_FAILURE category=TRANSACTION_TIMEOUT sqlState=NONE");
        assertThat(event.getThrowableProxy()).isNull();
    }
    private ILoggingEvent capture(Throwable failure) {
        var logger = (Logger) LoggerFactory.getLogger(ZoneSourceSqlDiagnostics.class);
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);
        try {
            ZoneSourceSqlDiagnostics.reportStoreFailure(failure);
            assertThat(appender.list).hasSize(1);
            return appender.list.get(0);
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }
}
