package ctu.project.duricare.knowledge.retrieval;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import com.google.common.util.concurrent.Futures;
import io.qdrant.client.PointIdFactory;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.ValueFactory;
import io.qdrant.client.grpc.Collections;
import io.qdrant.client.grpc.Points;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.knowledge.publication.dto.PublicationDtos;
import ctu.project.duricare.knowledge.publication.port.PublicationEmbeddingPort;
import ctu.project.duricare.knowledge.retrieval.client.QdrantGovernedQuery;
import ctu.project.duricare.knowledge.retrieval.client.QdrantKnowledgeCandidates;
import ctu.project.duricare.knowledge.retrieval.config.GovernedRetrievalRuntime;
import ctu.project.duricare.knowledge.retrieval.config.KnowledgeProperties;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeHit;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedKnowledgeRepository;
import ctu.project.duricare.knowledge.retrieval.service.GovernedGateService;
import ctu.project.duricare.knowledge.retrieval.service.GovernedRetrievalService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.filter;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class GovernedQueryAdapterTest {
    @Test
    void sharedVectorNativeFiltersExplicitNullAndDeadlinesUseNoStartupOrWriteCall() {
        var client = mock(QdrantClient.class);
        var embedding = mock(PublicationEmbeddingPort.class);
        var fp = new PublicationDtos.Fingerprint(1, "TEST", "TEST-fixed", 3, "COSINE", "governed");
        when(embedding.fingerprint()).thenReturn(fp);
        var query = new QdrantGovernedQuery(client, embedding, fp, "legacy", "doc_content");
        verifyNoInteractions(client);
        var vectors = Collections.CollectionParams.newBuilder()
                .setVectorsConfig(Collections.VectorsConfig.newBuilder().setParams(
                        Collections.VectorParams.newBuilder().setSize(3).setDistance(Collections.Distance.Cosine)))
                .build();
        var info = Collections.CollectionInfo.newBuilder()
                .setConfig(Collections.CollectionConfig.newBuilder().setParams(vectors)).build();
        when(client.getCollectionInfoAsync(anyString(), eq(Duration.ofSeconds(30))))
                .thenReturn(Futures.immediateFuture(info));
        float[] v = {1, 0, 0};
        when(embedding.embed("TEST query")).thenReturn(v);
        assertThat(query.embed("TEST query")).isSameAs(v);
        var id = UUID.randomUUID();
        var point = Points.ScoredPoint.newBuilder().setId(PointIdFactory.id(id)).setScore(.9f)
                .putPayload("stage", ValueFactory.nullValue()).putPayload("content", ValueFactory.value("TEST"))
                .build();
        when(client.searchAsync(any(Points.SearchPoints.class), eq(Duration.ofSeconds(30))))
                .thenReturn(Futures.immediateFuture(List.of(point)));
        var result = query.governed(v, GrowthStage.RA_HOA, KnowledgeEntry.Topic.IRRIGATION, 8);
        assertThat(result).hasSize(1);
        assertThat(result.get(0).payload()).containsEntry("stage", null);
        var request = ArgumentCaptor.forClass(Points.SearchPoints.class);
        verify(client).searchAsync(request.capture(), eq(Duration.ofSeconds(30)));
        assertThat(request.getValue().getCollectionName()).isEqualTo("governed");
        assertThat(request.getValue().getFilter())
                .isEqualTo(QdrantKnowledgeCandidates.filter(GrowthStage.RA_HOA, KnowledgeEntry.Topic.IRRIGATION));
        assertThat(request.getValue().getVectorList()).containsExactly(1f, 0f, 0f);
        assertThat(request.getValue().getLimit()).isEqualTo(8);
        verify(client).getCollectionInfoAsync("legacy", Duration.ofSeconds(30));
        verify(client).getCollectionInfoAsync("governed", Duration.ofSeconds(30));
        verifyNoMoreInteractions(client);
        verify(embedding).embed("TEST query");
    }

    @Test
    void collectionMetricMismatchRejectsBeforeEmbeddingAndNeverProvisions() {
        var client = mock(QdrantClient.class);
        var e = mock(PublicationEmbeddingPort.class);
        var fp = new PublicationDtos.Fingerprint(1, "TEST", "TEST-fixed", 3, "COSINE", "gov");
        when(e.fingerprint()).thenReturn(fp);
        var query = new QdrantGovernedQuery(client, e, fp, "legacy", "doc_content");
        var params = Collections.CollectionParams.newBuilder()
                .setVectorsConfig(Collections.VectorsConfig.newBuilder().setParams(
                        Collections.VectorParams.newBuilder().setSize(3).setDistance(Collections.Distance.Dot)))
                .build();
        when(client.getCollectionInfoAsync(anyString(), any()))
                .thenReturn(Futures.immediateFuture(Collections.CollectionInfo.newBuilder()
                        .setConfig(Collections.CollectionConfig.newBuilder().setParams(params)).build()));
        assertThatThrownBy(() -> query.embed("TEST")).isInstanceOf(IllegalStateException.class);
        verify(e, never()).embed(anyString());
        assertThatThrownBy(() -> new QdrantGovernedQuery(client, e, fp, "gov", "doc_content"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void governedMetadataOutageStillReturnsLegacyWithOneEmbedding() {
        var client = mock(QdrantClient.class);
        var e = mock(PublicationEmbeddingPort.class);
        var fp = new PublicationDtos.Fingerprint(1, "TEST", "TEST-fixed", 3, "COSINE", "gov");
        when(e.fingerprint()).thenReturn(fp);
        var adapter = new QdrantGovernedQuery(client, e, fp, "legacy", "doc_content");
        var params = Collections.CollectionParams.newBuilder()
                .setVectorsConfig(Collections.VectorsConfig.newBuilder().setParams(
                        Collections.VectorParams.newBuilder().setSize(3).setDistance(Collections.Distance.Cosine)))
                .build();
        when(client.getCollectionInfoAsync("legacy", Duration.ofSeconds(30)))
                .thenReturn(Futures.immediateFuture(Collections.CollectionInfo.newBuilder()
                        .setConfig(Collections.CollectionConfig.newBuilder().setParams(params)).build()));
        when(client.getCollectionInfoAsync("gov", Duration.ofSeconds(30))).thenReturn(
                Futures.immediateFailedFuture(new IllegalStateException("TEST governed metadata unavailable")));
        when(e.embed("TEST")).thenReturn(new float[]{1, 0, 0});
        var old = Points.ScoredPoint.newBuilder().setId(PointIdFactory.id(UUID.randomUUID())).setScore(.9f)
                .putPayload("id", ValueFactory.value("TEST-old"))
                .putPayload("doc_content", ValueFactory.value("TEST old content"))
                .putPayload("tier", ValueFactory.value("A")).putPayload("sourceName", ValueFactory.value("TEST source"))
                .build();
        when(client.searchAsync(any(Points.SearchPoints.class), any(Duration.class)))
                .thenReturn(Futures.immediateFuture(List.of(old)));
        var runtime = mock(GovernedRetrievalRuntime.class);
        when(runtime.requireReady()).thenReturn(adapter);
        var service = new GovernedRetrievalService(runtime, mock(GovernedKnowledgeRepository.class),
                mock(GovernedGateService.class), new KnowledgeProperties());
        var evidence = new GovernedEvidence();
        assertThat(service.search("TEST", null, null, evidence)).extracting(KnowledgeHit::id)
                .containsExactly("TEST-old");
        assertThat(evidence.diagnostics().get(0).status()).isEqualTo("UNAVAILABLE");
        verify(e, times(1)).embed("TEST");
        verify(client, times(1)).searchAsync(any(Points.SearchPoints.class), any(Duration.class));
    }
}
