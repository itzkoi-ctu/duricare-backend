package ctu.project.DuriCare.knowledge.governance;

import ctu.project.DuriCare.agent.knowledge.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class GovernedRuntimeTest {
    PublicationConfig config = mock(PublicationConfig.class);
    PublicationSchema pub = mock(PublicationSchema.class);
    GovernedEvidenceSchema evidence = mock(GovernedEvidenceSchema.class);
    KnowledgeProperties properties = new KnowledgeProperties();
    DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
    GovernedQueryPort port = mock(GovernedQueryPort.class);
    PublicationDtos.Fingerprint fingerprint = new PublicationDtos.Fingerprint(1, "TEST-model", "TEST-fixed", 3, "COSINE", "TEST-governed");

    @BeforeEach
    void setup() {
        when(config.fingerprint()).thenReturn(fingerprint);
        when(port.fingerprint()).thenReturn(fingerprint);
    }

    GovernedRetrievalRuntime runtime(boolean on, int rounds) {
        return new GovernedRetrievalRuntime(on, rounds, config, pub, evidence, properties, beans.getBeanProvider(GovernedQueryPort.class));
    }

    @Test
    void defaultsOffDoNotResolveAdapterOrReadDatabaseAndGateDenies() {
        var r = runtime(false, 8);
        r.afterPropertiesSet();
        assertThat(r.permitsActivation()).isFalse();
        verifyNoInteractions(config, pub, evidence, port);
    }

    @Test
    void validCapabilitiesCheckSchemaAndFingerprintWithoutAnyProviderCalls() {
        beans.registerSingleton("query", port);
        var r = runtime(true, 8);
        r.afterPropertiesSet();
        assertThat(r.permitsActivation()).isTrue();
        verify(pub, times(2)).requireWorkerReady();
        verify(evidence, times(2)).requireReady();
        verify(port, times(2)).fingerprint();
        verifyNoMoreInteractions(port);
    }

    @Test
    void absentOrAmbiguousExplicitAdapterAndFingerprintMismatchFailStartup() {
        assertThatThrownBy(() -> runtime(true, 8).afterPropertiesSet()).isInstanceOf(IllegalStateException.class);
        beans.registerSingleton("one", port);
        beans.registerSingleton("two", mock(GovernedQueryPort.class));
        assertThatThrownBy(() -> runtime(true, 8).afterPropertiesSet()).isInstanceOf(IllegalStateException.class);
        beans.destroySingleton("two");
        when(port.fingerprint()).thenReturn(new PublicationDtos.Fingerprint(1, "TEST-other", "TEST-fixed", 3, "COSINE", "TEST-governed"));
        assertThatThrownBy(() -> runtime(true, 8).afterPropertiesSet()).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void invalidCandidateOrRoundBudgetsRejectRatherThanClamp() {
        beans.registerSingleton("query", port);
        properties.getRank().setCandidates(9);
        assertThatThrownBy(() -> runtime(true, 8).afterPropertiesSet()).isInstanceOf(IllegalStateException.class).hasMessageContaining("BUDGET");
        properties.getRank().setCandidates(8);
        for (int n : new int[]{0, 9})
            assertThatThrownBy(() -> runtime(true, n).afterPropertiesSet()).isInstanceOf(IllegalStateException.class).hasMessageContaining("BUDGET");
    }

    @Test
    void absentReceiptSchemaOrEvidenceColumnsAndCollectionCollisionDeny() {
        beans.registerSingleton("query", port);
        doThrow(new PublicationException(503, "publication_schema_not_ready")).when(pub).requireWorkerReady();
        assertThatThrownBy(() -> runtime(true, 8).afterPropertiesSet()).isInstanceOf(PublicationException.class);
        doNothing().when(pub).requireWorkerReady();
        doThrow(new IllegalStateException("EVIDENCE_MISSING")).when(evidence).requireReady();
        assertThatThrownBy(() -> runtime(true, 8).afterPropertiesSet()).hasMessageContaining("EVIDENCE");
        assertThatThrownBy(() -> new PublicationConfig(true, false, false, false, "TEST", "TEST", 3, "same", "same").afterPropertiesSet()).isInstanceOf(PublicationException.class);
    }
}
