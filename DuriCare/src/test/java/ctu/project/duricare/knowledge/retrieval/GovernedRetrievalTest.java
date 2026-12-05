package ctu.project.duricare.knowledge.retrieval;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.dao.DataAccessResourceFailureException;

import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.knowledge.publication.dto.PublicationDtos;
import ctu.project.duricare.knowledge.retrieval.client.QdrantKnowledgeCandidates;
import ctu.project.duricare.knowledge.retrieval.config.GovernedRetrievalRuntime;
import ctu.project.duricare.knowledge.retrieval.config.KnowledgeProperties;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedKnowledgeCandidate;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeHit;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeProvenance;
import ctu.project.duricare.knowledge.retrieval.port.GovernedQueryPort;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedKnowledgeRepository;
import ctu.project.duricare.knowledge.retrieval.service.GovernedGateService;
import ctu.project.duricare.knowledge.retrieval.service.GovernedRetrievalService;
import ctu.project.duricare.knowledge.retrieval.service.KnowledgeSearchService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.anyList;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.calls;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.same;
import static org.mockito.Mockito.startsWith;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class GovernedRetrievalTest {
    GovernedRetrievalRuntime runtime = mock(GovernedRetrievalRuntime.class);
    GovernedKnowledgeRepository rows = mock(GovernedKnowledgeRepository.class);
    GovernedGateService gates = mock(GovernedGateService.class);
    GovernedQueryPort port = mock(GovernedQueryPort.class);
    KnowledgeProperties props = new KnowledgeProperties();
    GovernedRetrievalService service = new GovernedRetrievalService(runtime, rows, gates, props);
    float[] vector = {1, 0, 0};

    @BeforeEach
    void setup() {
        when(runtime.enabled()).thenReturn(true);
        when(runtime.requireReady()).thenReturn(port);
        when(port.fingerprint()).thenReturn(
                new PublicationDtos.Fingerprint(1, "TEST-model", "TEST-fixed", 3, "COSINE", "TEST-governed"));
        when(port.embed(anyString())).thenReturn(vector);
        when(port.legacy(any(), any(), any(), anyInt())).thenReturn(List.of());
        when(port.governed(any(), any(), any(), anyInt())).thenReturn(List.of());
        when(port.governedPage(any(), any(), any(), anyInt())).thenCallRealMethod();
        when(gates.acceptSelected(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(rows.validate(anyList(), any(), any())).thenReturn(List.of());
    }

    Document legacy(String id, double score) {
        return Document.builder().id(id).text("TEST shared content")
                .metadata(Map.of("id", id, "tier", "A", "sourceName", "TEST same title")).score(score).build();
    }

    GovernedKnowledgeCandidate point(int id) {
        return new GovernedKnowledgeCandidate(new UUID(0, id), .9, Map.of());
    }

    KnowledgeHit hit(int id, double score) {
        var p = new KnowledgeProvenance("GOVERNED", new UUID(1, id), new UUID(2, id), new UUID(0, id), new UUID(3, id),
                1, new UUID(4, id), "TEST locator", "a".repeat(64), "b".repeat(64), "DURI-1B-v1");
        return new KnowledgeHit(p.hitId(), "TEST shared content", "TEST same title", KnowledgeEntry.Tier.B, null, score,
                0, 0, p);
    }

    @Test
    void refillReusesOneVectorAndHonorsStageTopicAndC2C4C8CBudget() {
        var calls = new ArrayList<Integer>();
        when(port.governed(same(vector), eq(GrowthStage.RA_HOA), eq(KnowledgeEntry.Topic.IRRIGATION), anyInt()))
                .thenAnswer(inv -> {
                    int limit = inv.getArgument(3);
                    calls.add(limit);
                    return IntStream.rangeClosed(1, limit).mapToObj(this::point).toList();
                });
        var collector = new GovernedEvidence();
        assertThat(service.search("TEST query", GrowthStage.RA_HOA, KnowledgeEntry.Topic.IRRIGATION, collector))
                .isEmpty();
        assertThat(calls).containsExactly(8, 16, 32, 64);
        verify(port, times(1)).embed("TEST query");
        verify(port).legacy(same(vector), eq(GrowthStage.RA_HOA), eq(KnowledgeEntry.Topic.IRRIGATION), eq(8));
        assertThat(collector.diagnostics()).singleElement().satisfies(d -> {
            assertThat(d.status()).isEqualTo("BUDGET_EXHAUSTED");
            assertThat(d.distinctPoints()).isEqualTo(64);
            assertThat(d.rejected()).isEqualTo(64);
        });
    }

    @Test
    void finiteValidSubsetExhaustionStopsWithoutClaimingCollectionCompleteness() {
        when(port.governed(any(), any(), any(), eq(8))).thenReturn(List.of(point(1), point(2)));
        when(rows.validate(anyList(), any(), any())).thenReturn(List.of(hit(2, .7)));
        var e = new GovernedEvidence();
        assertThat(service.search("TEST", null, null, e)).hasSize(1);
        assertThat(e.diagnostics().get(0).status()).isEqualTo("EXHAUSTED");
        verify(port, times(1)).governed(any(), any(), any(), anyInt());
    }

    @Test
    void validCStopsEarlyAndRawMergeDoesNotDeduplicateTextAcrossNamespaces() {
        when(port.legacy(any(), any(), any(), anyInt())).thenReturn(List.of(legacy("z", .9), legacy("z", .5)));
        when(port.governed(any(), any(), any(), anyInt())).thenReturn(List.of(point(1)));
        when(rows.validate(anyList(), any(), any())).thenReturn(List.of(hit(1, .9), hit(1, .8), hit(2, .85)));
        var pool = service.pool("TEST", null, null);
        assertThat(pool.hits()).hasSize(3);
        assertThat(pool.hits().get(0).id()).startsWith("G:");
        assertThat(pool.hits().get(1).id()).isEqualTo("z");
        assertThat(service.rank(pool, KnowledgeProperties.Mode.WEIGHTED)).extracting(KnowledgeHit::id).contains("z",
                hit(1, .9).id());
    }

    @Test
    void governedVectorAndPgOutagesReturnLegacyOnlyUnavailable() {
        when(port.legacy(any(), any(), any(), anyInt())).thenReturn(List.of(legacy("old", .8)));
        when(port.governed(any(), any(), any(), anyInt())).thenThrow(new IllegalStateException("TEST vector outage"));
        var e = new GovernedEvidence();
        assertThat(service.search("TEST", null, null, e)).extracting(KnowledgeHit::id).containsExactly("old");
        assertThat(e.diagnostics().get(0).status()).isEqualTo("UNAVAILABLE");
        doReturn(List.of(point(1))).when(port).governed(any(), any(), any(), anyInt());
        when(rows.validate(anyList(), any(), any())).thenThrow(new DataAccessResourceFailureException("TEST PG down"));
        assertThat(service.pool("TEST", null, null).diagnostic().status()).isEqualTo("UNAVAILABLE");
    }

    @Test
    void legacyAuthFailureDoesNotTryGovernedAsBypass() {
        when(port.legacy(any(), any(), any(), anyInt()))
                .thenThrow(new IllegalStateException("TEST legacy auth failure"));
        assertThatThrownBy(() -> service.search("TEST", null, null, new GovernedEvidence()))
                .isInstanceOf(IllegalStateException.class);
        verify(port, never()).governed(any(), any(), any(), anyInt());
    }

    @Test
    void separateRequestsEmbedSeparatelyWithoutCrossUserCache() {
        service.search("TEST same query", null, null, new GovernedEvidence());
        service.search("TEST same query", null, null, new GovernedEvidence());
        verify(port, times(2)).embed("TEST same query");
    }

    @Test
    void legacyNonfiniteSanitizationAndWeightedThresholdStayBaseline() {
        when(port.legacy(any(), any(), any(), anyInt()))
                .thenReturn(List.of(legacy("nan", Double.NaN), legacy("valid", .8)));
        props.setMinFinalScore(.5);
        var result = service.search("TEST", null, null, new GovernedEvidence());
        assertThat(result).extracting(KnowledgeHit::id).containsExactly("valid");
        assertThat(result.get(0).finalScore()).isCloseTo(.86, within(.000001));
    }

    @Test
    void flagOffUsesOriginalCandidateCallAndNoGovernedOrPgLookup() {
        var candidates = mock(QdrantKnowledgeCandidates.class);
        var provider = new DefaultListableBeanFactory();
        provider.registerSingleton("integration", service);
        when(runtime.enabled()).thenReturn(false);
        when(candidates.fetch("TEST", null, null, 8)).thenReturn(List.of(legacy("old", .8)));
        var search = new KnowledgeSearchService(candidates, props,
                provider.getBeanProvider(GovernedRetrievalService.class));
        assertThat(search.search("TEST", null, null)).extracting(KnowledgeHit::id).containsExactly("old");
        verify(candidates, times(1)).fetch("TEST", null, null, 8);
        verifyNoInteractions(port, rows, gates);
    }
}
