package ctu.project.duricare.knowledge.retrieval;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.transaction.TransactionTimedOutException;

import ctu.project.duricare.knowledge.governance.exception.GovernanceException;
import ctu.project.duricare.knowledge.publication.exception.PublicationException;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence.RejectionReason;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;
import ctu.project.duricare.knowledge.retrieval.service.EvidenceDiagnostics;
import ctu.project.duricare.knowledge.retrieval.service.EvidenceDiagnostics.RetrievalPhase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Real retrieval algorithm with controlled failures; no actual Qdrant/PG/embedding request. */
class GovernedRetrievalUnavailableTest {
    private final GovernedRetrievalTest fixture = new GovernedRetrievalTest();
    private final Logger logger = (Logger) LoggerFactory.getLogger(EvidenceDiagnostics.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
    private final GovernedEvidence evidence = new GovernedEvidence(UUID.randomUUID().toString());

    @BeforeEach
    void setup() {
        fixture.setup();
        appender.start();
        logger.addAppender(appender);
        when(fixture.port.legacy(any(), any(), any(), anyInt())).thenReturn(List.of(
                Document.builder().id("TEST-legacy").text("SECRET legacy content").score(.8).build()));
        when(fixture.port.governed(any(), any(), any(), anyInt())).thenReturn(
                IntStream.rangeClosed(1, 7).mapToObj(fixture::point).toList());
        when(fixture.rows.validate(anyList(), any(), any())).thenReturn(List.of(fixture.hit(1, .9)));
    }

    @AfterEach
    void detach() {
        logger.detachAppender(appender);
        appender.stop();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GOVERNED_SEARCH", "CANDIDATE_VALIDATION", "SELECTION_ADMISSION"})
    void reportsExactUnavailableStageButPreservesLegacyFallbackAndDoesNotRejectCollector(String phase) {
        switch (phase) {
            case "GOVERNED_SEARCH" -> when(fixture.port.governed(any(), any(), any(), anyInt()))
                    .thenThrow(new IllegalStateException("SECRET provider error"));
            case "CANDIDATE_VALIDATION" -> when(fixture.rows.validate(anyList(), any(), any()))
                    .thenThrow(new QueryTimeoutException("SECRET SQL query",
                            new SQLException("SECRET DB error", "57014")));
            default -> when(fixture.gates.acceptSelected(anyList()))
                    .thenThrow(new TransactionTimedOutException("SECRET expired transaction"));
        }

        var result = fixture.service.search("SECRET question", null, null, evidence);

        assertThat(result).extracting(hit -> hit.id()).containsExactly("TEST-legacy");
        assertThat(result.get(0).tier()).isEqualTo(KnowledgeEntry.Tier.UNKNOWN);
        assertThat(evidence.diagnostics()).singleElement().satisfies(d -> assertThat(d.status())
                .isEqualTo("UNAVAILABLE"));
        assertThat(evidence.rejected()).isFalse();
        assertThat(evidence.rejectionReason()).isEqualTo(RejectionReason.UNSPECIFIED);
        assertThat(evidence.used()).isFalse();
        assertThat(appender.list).singleElement().satisfies(event -> {
            assertThat(event.getFormattedMessage()).contains("requestId=" + evidence.requestId(),
                    "phase=" + phase, "rejectedCountReliable=false", "fallback=LEGACY_ONLY")
                    .doesNotContain("SECRET");
            assertThat(event.getThrowableProxy()).isNull();
            if (phase.equals("CANDIDATE_VALIDATION")) {
                assertThat(event.getFormattedMessage()).contains("sqlState=57014", "failureType=QueryTimeoutException",
                        "distinctPoints=7");
            }
        });
        verify(fixture.port, times(1)).governed(any(), any(), any(), anyInt());
    }

    @Test
    void successHasNoUnavailableEventAndPreservesGovernedReferences() {
        var result = fixture.service.search("TEST query", null, null, evidence);
        assertThat(result).anySatisfy(hit -> assertThat(hit.provenance()).isNotNull());
        assertThat(evidence.diagnostics().get(0).status()).isEqualTo("EXHAUSTED");
        assertThat(appender.list).isEmpty();
        assertThat(evidence.used()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"publication_schema_not_ready", "origin_schema_not_ready"})
    void recordsKnownDomainCodeEvenWhenUpstreamSchemaGuardHasDiscardedSqlCause(String code) {
        RuntimeException failure = code.startsWith("publication")
                ? new PublicationException(503, code) : new GovernanceException(503, code);
        when(fixture.rows.validate(anyList(), any(), any())).thenThrow(failure);

        fixture.service.search("TEST query", null, null, evidence);

        assertThat(appender.list).singleElement().satisfies(event -> assertThat(event.getFormattedMessage())
                .contains("phase=CANDIDATE_VALIDATION", "domainCode=" + code));
    }

    @Test
    void unexpectedOrNullDomainCodeCannotInjectLogsOrBreakTheFallbackDiagnostic() {
        for (String code : new String[] {"SECRET\nFORGED=true", null}) {
            EvidenceDiagnostics.retrievalUnavailable(evidence, RetrievalPhase.CANDIDATE_VALIDATION,
                    new PublicationException(503, code), 1, 7, 25);
        }
        assertThat(appender.list).hasSize(2).allSatisfy(event -> {
            assertThat(event.getFormattedMessage()).contains("domainCode=NONE").doesNotContain("SECRET", "FORGED");
            assertThat(event.getThrowableProxy()).isNull();
        });
    }
}
