package ctu.project.duricare.care.planning;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import ctu.project.duricare.care.planning.service.CareCommandCodec;
import ctu.project.duricare.care.planning.service.CarePlanDocuments;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeProvenance;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedKnowledgeRepository;
import ctu.project.duricare.knowledge.retrieval.service.CareAiKnowledgeAdapter;
import ctu.project.duricare.knowledge.retrieval.service.KnowledgeSearchService;
import ctu.project.duricare.knowledge.retrieval.service.CareRuleEvidenceAdapter;
import ctu.project.duricare.knowledge.publication.exception.PublicationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CareBudgetEvidenceReadTest {
    @AfterEach
    void resetThreadTransaction() {
        TransactionSynchronizationManager.clear();
    }

    @Test
    void readEligibilityUsesSameAuthoritativeRepositoryWithoutTakingMutationLocksOrSearching() {
        var search = mock(KnowledgeSearchService.class);
        var repository = mock(GovernedKnowledgeRepository.class);
        var adapter = new CareAiKnowledgeAdapter(search, repository);
        when(search.governedEnabled()).thenReturn(true);
        var reference = new KnowledgeProvenance("GOVERNED", UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), 1, UUID.randomUUID(), "TEST-page", "a".repeat(64), "b".repeat(64), "DURI-1B-v1");
        var sources = CareCommandCodec.JSON.createArrayNode().add(CarePlanDocuments.object()
                .set("reference", CareCommandCodec.JSON.valueToTree(reference)));
        TransactionSynchronizationManager.setActualTransactionActive(true);
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(true);
        when(repository.eligible(List.of(reference))).thenReturn(true);
        assertThat(adapter.eligible(sources)).isTrue();
        verify(repository, never()).lockHeads(any());
        verify(search, never()).search(any(), any(), any());
        when(repository.eligible(List.of(reference))).thenReturn(false);
        assertThat(adapter.eligible(sources)).isFalse();
        when(repository.eligible(List.of(reference))).thenThrow(new DataAccessResourceFailureException("TEST SQL"));
        assertThatThrownBy(() -> adapter.eligible(sources)).isInstanceOf(DataAccessResourceFailureException.class);
    }

    @Test
    void missingMalformedAndOutsideTransactionReferencesFailClosed() {
        var search = mock(KnowledgeSearchService.class);
        var repository = mock(GovernedKnowledgeRepository.class);
        var adapter = new CareAiKnowledgeAdapter(search, repository);
        when(search.governedEnabled()).thenReturn(true);
        assertThat(adapter.eligible(null)).isFalse();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        assertThat(adapter.eligible(CareCommandCodec.JSON.createArrayNode())).isFalse();
        assertThat(adapter.eligible(CareCommandCodec.JSON.createArrayNode()
                .add(CarePlanDocuments.object().put("reference", "malformed")))).isFalse();
        verify(repository, never()).lockHeads(any());
        verify(repository, never()).eligible(any());
    }

    @Test
    void readRuleEligibilityPropagatesUnavailableStoreWhileMutationPolicyStaysUnchanged() {
        var repository = mock(GovernedKnowledgeRepository.class);
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("fixture", repository);
        var adapter = new CareRuleEvidenceAdapter(beans.getBeanProvider(GovernedKnowledgeRepository.class));
        var reference = new KnowledgeProvenance("GOVERNED", UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), 1, UUID.randomUUID(), "TEST-page", "a".repeat(64), "b".repeat(64), "DURI-1B-v1");
        var references = CareCommandCodec.JSON.createArrayNode().add(CareCommandCodec.JSON.valueToTree(reference));
        when(repository.eligible(any())).thenThrow(new DataAccessResourceFailureException("TEST SQL aborted"));
        assertThat(adapter.eligible(references)).isFalse();
        assertThatThrownBy(() -> adapter.eligibleRead(references))
                .isInstanceOf(DataAccessResourceFailureException.class);
        doThrow(new PublicationException(503, "publication_schema_not_ready")).when(repository).eligible(any());
        assertThat(adapter.eligible(references)).isFalse();
        assertThatThrownBy(() -> adapter.eligibleRead(references))
                .isInstanceOf(DataAccessResourceFailureException.class);
    }
}
