package ctu.project.duricare.knowledge.retrieval;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.google.common.util.concurrent.Futures;
import io.qdrant.client.PointIdFactory;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.grpc.Collections;
import io.qdrant.client.grpc.Points;
import org.junit.jupiter.api.Test;

import ctu.project.duricare.knowledge.publication.dto.PublicationDtos;
import ctu.project.duricare.knowledge.publication.port.PublicationEmbeddingPort;
import ctu.project.duricare.knowledge.retrieval.client.QdrantGovernedQuery;
import ctu.project.duricare.knowledge.retrieval.config.GovernedRetrievalRuntime;
import ctu.project.duricare.knowledge.retrieval.config.KnowledgeProperties;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedKnowledgeCandidate;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeHit;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeProvenance;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedKnowledgeRepository;
import ctu.project.duricare.knowledge.retrieval.service.GovernedGateService;
import ctu.project.duricare.knowledge.retrieval.service.GovernedRetrievalService;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyList;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ReviewerMalformedPointRefillTest {
    @Test
    void fullPageOfForeignPointIdsMustNotHideValidGovernedCandidateOnRefill() {
        var client = mock(QdrantClient.class);
        var embedding = mock(PublicationEmbeddingPort.class);
        var fp = new PublicationDtos.Fingerprint(1, "TEST", "TEST-fixed", 3, "COSINE", "gov");
        when(embedding.fingerprint()).thenReturn(fp);
        when(embedding.embed("TEST query")).thenReturn(new float[]{1, 0, 0});
        var adapter = new QdrantGovernedQuery(client, embedding, fp, "legacy", "doc_content");
        var params = Collections.CollectionParams.newBuilder()
                .setVectorsConfig(Collections.VectorsConfig.newBuilder().setParams(
                        Collections.VectorParams.newBuilder().setSize(3).setDistance(Collections.Distance.Cosine)))
                .build();
        var info = Collections.CollectionInfo.newBuilder()
                .setConfig(Collections.CollectionConfig.newBuilder().setParams(params)).build();
        when(client.getCollectionInfoAsync(anyString(), any(Duration.class))).thenReturn(Futures.immediateFuture(info));
        var uuid = UUID.randomUUID();
        var valid = Points.ScoredPoint.newBuilder().setId(PointIdFactory.id(uuid)).setScore(.8f).build();
        var first = new ArrayList<Points.ScoredPoint>();
        for (int i = 1; i <= 8; i++) {
            first.add(Points.ScoredPoint.newBuilder().setId(PointIdFactory.id((long) i)).setScore(.99f).build());
        }
        var second = new ArrayList<>(first);
        second.add(valid);
        var limits = new ArrayList<Long>();
        when(client.searchAsync(any(Points.SearchPoints.class), any(Duration.class))).thenAnswer(i -> {
            Points.SearchPoints request = i.getArgument(0);
            if (request.getCollectionName().equals("legacy")) {
                return Futures.immediateFuture(List.of());
            }
            limits.add(request.getLimit());
            return Futures.immediateFuture(request.getLimit() == 8 ? first : second);
        });
        var ref = new KnowledgeProvenance("GOVERNED", UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), 1, UUID.randomUUID(), "TEST locator", "a".repeat(64), "b".repeat(64), "DURI-1B-v1");
        var hit = new KnowledgeHit(ref.hitId(), "TEST valid PG content", "TEST source", KnowledgeEntry.Tier.A, null, .8,
                0, 0, ref);
        var rows = mock(GovernedKnowledgeRepository.class);
        when(rows.validate(anyList(), any(), any())).thenAnswer(i -> {
            List<GovernedKnowledgeCandidate> candidates = i.getArgument(0);
            return candidates.stream().anyMatch(c -> c.pointId().equals(uuid)) ? List.of(hit) : List.of();
        });
        var gates = mock(GovernedGateService.class);
        when(gates.acceptSelected(anyList())).thenAnswer(i -> i.getArgument(0));
        var runtime = mock(GovernedRetrievalRuntime.class);
        when(runtime.requireReady()).thenReturn(adapter);
        var service = new GovernedRetrievalService(runtime, rows, gates, new KnowledgeProperties());
        var result = service.search("TEST query", null, null, new GovernedEvidence());
        System.out.println("REVIEW refill limits=" + limits + " resultCount=" + result.size());
        assertThat(result).as("A full raw top-8 page requires a bounded refill before declaring exhaustion")
                .extracting(KnowledgeHit::id).containsExactly(ref.hitId());
        assertThat(limits).containsExactly(8L, 16L);
    }
}
