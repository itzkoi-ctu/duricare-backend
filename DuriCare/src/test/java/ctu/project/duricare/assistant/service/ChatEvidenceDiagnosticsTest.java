package ctu.project.duricare.assistant.service;

import java.util.List;
import java.util.UUID;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.prompt.Prompt;

import ctu.project.duricare.assistant.conversation.service.ToolInvocationRecorder;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence.RejectionReason;
import ctu.project.duricare.knowledge.retrieval.service.EvidenceDiagnostics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Scripted providers use the existing real ChatClient/advisor/tool test fixture, never provider HTTP. */
class ChatEvidenceDiagnosticsTest {
    private final GovernedAgentConsumerTest fixture = new GovernedAgentConsumerTest();
    private final Logger logger = (Logger) LoggerFactory.getLogger(EvidenceDiagnostics.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
    private final String requestId = UUID.randomUUID().toString();

    @BeforeEach
    void setup() {
        fixture.setup();
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void detach() {
        logger.detachAppender(appender);
        appender.stop();
    }

    @ParameterizedTest
    @ValueSource(strings = {"deepseek", "gemini"})
    void unsupportedCitationKeepsRefusalAndCorrelatesWithToolRequest(String provider) {
        fixture.chatProvider = provider;
        var model = provider.equals("deepseek") ? fixture.fallback : fixture.primary;
        when(model.call(any(Prompt.class))).thenReturn(fixture.tool(),
                fixture.answer("SECRET_DRAFT\nCăn cứ: SECRET fabricated source (tầng B)"));
        var result = fixture.service().ask("TEST question", List.of(), null, new ToolInvocationRecorder(requestId));

        assertThat(result.value()).isEqualTo(GovernedEvidence.REFUSAL);
        assertThat(result.evidence().requestId()).isEqualTo(requestId);
        assertThat(result.evidence().rejectionReason()).isEqualTo(RejectionReason.UNSUPPORTED_CITATION);
        assertThat(appender.list).anySatisfy(event -> assertThat(event.getFormattedMessage())
                .contains("requestId=" + requestId, "phase=ANSWER_GROUNDING", "reason=UNSUPPORTED_CITATION"));
        assertThat(appender.list).allSatisfy(event -> assertThat(event.getFormattedMessage()).doesNotContain("SECRET"));
        verify(model, times(2)).call(any(Prompt.class));
    }

    @Test
    void deepseekQuotaFallbackKeepsSameCorrelationAndDoesNotRetryRejectedAnswer() {
        fixture.chatProvider = "deepseek";
        when(fixture.fallback.call(any(Prompt.class))).thenThrow(new DeepSeekChatErrorHandler.ChatQuotaExceeded());
        when(fixture.primary.call(any(Prompt.class))).thenReturn(fixture.tool(),
                fixture.answer("Căn cứ: TEST fabricated (tầng B)"));

        var result = fixture.service().ask("TEST question", List.of(), null, new ToolInvocationRecorder(requestId));

        assertThat(result.value()).isEqualTo(GovernedEvidence.REFUSAL);
        assertThat(result.evidence().requestId()).isEqualTo(requestId);
        assertThat(result.evidence().rejectionReason()).isEqualTo(RejectionReason.UNSUPPORTED_CITATION);
        verify(fixture.fallback, times(1)).call(any(Prompt.class));
        verify(fixture.primary, times(2)).call(any(Prompt.class));
    }

    @Test
    void missingFreshRetrievalIsDistinguishedFromAnUnsupportedPairAfterRetrieval() {
        fixture.chatProvider = "deepseek";
        when(fixture.fallback.call(any(Prompt.class)))
                .thenReturn(fixture.answer("Căn cứ: TEST old source (tầng A)"), fixture.answer("TEST no fresh search"));

        var result = fixture.service().ask("TEST question", List.of(), null, new ToolInvocationRecorder(requestId));

        assertThat(result.value()).isEqualTo(GovernedEvidence.REFUSAL);
        assertThat(result.evidence().rejectionReason()).isEqualTo(RejectionReason.MISSING_CURRENT_RETRIEVAL);
        verify(fixture.fallback, times(2)).call(any(Prompt.class));
    }

    @Test
    void lastAdmissionRejectionProducesCorrelatedDiagnosticWithoutLeakingAnswer() {
        fixture.chatProvider = "deepseek";
        when(fixture.fallback.call(any(Prompt.class))).thenReturn(fixture.tool(), fixture.answer("SECRET_DRAFT"));
        when(fixture.gates.admitAnswer(any(), anyString())).thenThrow(new GovernedEvidence.Rejected());

        var result = fixture.service().ask("TEST question", List.of(), null, new ToolInvocationRecorder(requestId));

        assertThat(result.value()).isEqualTo(GovernedEvidence.REFUSAL);
        assertThat(result.evidence().rejectionReason()).isEqualTo(RejectionReason.ANSWER_ADMISSION_FAILED);
        assertThat(appender.list).anySatisfy(event -> assertThat(event.getFormattedMessage())
                .contains("requestId=" + requestId, "phase=ANSWER_ADMISSION", "reason=ANSWER_ADMISSION_FAILED")
                .doesNotContain("SECRET_DRAFT"));
    }

    @Test
    void validAnswerKeepsOutputAndDoesNotEmitRejectionDiagnostic() {
        fixture.chatProvider = "deepseek";
        when(fixture.fallback.call(any(Prompt.class))).thenReturn(fixture.tool(),
                fixture.answer("TEST advice\nCăn cứ: TEST approved source (tầng A)"));

        var result = fixture.service().ask("TEST question", List.of(), null, new ToolInvocationRecorder(requestId));

        assertThat(result.value()).endsWith("TEST server-rendered citation");
        assertThat(result.evidence().rejectionReason()).isEqualTo(RejectionReason.UNSPECIFIED);
        assertThat(appender.list).noneSatisfy(event -> assertThat(event.getFormattedMessage())
                .contains("Agent evidence rejected"));
        assertThat(appender.list).anySatisfy(event -> assertThat(event.getFormattedMessage())
                .contains("Agent evidence retrieved", "requestId=" + requestId, "governedHits=1"));
    }
}
