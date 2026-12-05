package ctu.project.duricare.knowledge.retrieval;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.LongFunction;
import java.util.stream.IntStream;

import com.google.common.util.concurrent.Futures;
import io.qdrant.client.PointIdFactory;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.grpc.Collections;
import io.qdrant.client.grpc.Common.PointId;
import io.qdrant.client.grpc.Points;
import org.junit.jupiter.api.Test;

import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.knowledge.publication.dto.PublicationDtos;
import ctu.project.duricare.knowledge.publication.port.PublicationEmbeddingPort;
import ctu.project.duricare.knowledge.retrieval.client.QdrantGovernedQuery;
import ctu.project.duricare.knowledge.retrieval.client.QdrantKnowledgeCandidates;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.filter;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyList;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GovernedRawPageTest {
    final QdrantClient client = mock(QdrantClient.class);
    final PublicationEmbeddingPort embedding = mock(PublicationEmbeddingPort.class);
    final GovernedKnowledgeRepository rows = mock(GovernedKnowledgeRepository.class);
    final GovernedGateService gates = mock(GovernedGateService.class);
    final List<Long> limits = new ArrayList<>();
    final UUID validId = UUID.randomUUID();
    final KnowledgeProvenance ref = new KnowledgeProvenance("GOVERNED", UUID.randomUUID(), UUID.randomUUID(),
            UUID.randomUUID(), UUID.randomUUID(), 1, UUID.randomUUID(), "TEST locator", "a".repeat(64), "b".repeat(64),
            "DURI-1B-v1");
    final KnowledgeHit hit = new KnowledgeHit(ref.hitId(), "TEST PG content", "TEST source", KnowledgeEntry.Tier.A,
            null, .8, 0, 0, ref);

    GovernedRetrievalService service(LongFunction<List<Points.ScoredPoint>> pages) {
        var fp = new PublicationDtos.Fingerprint(1, "TEST", "TEST-fixed", 3, "COSINE", "gov");
        when(embedding.fingerprint()).thenReturn(fp);
        when(embedding.embed(anyString())).thenReturn(new float[]{1, 0, 0});
        var params = Collections.CollectionParams.newBuilder()
                .setVectorsConfig(Collections.VectorsConfig.newBuilder().setParams(
                        Collections.VectorParams.newBuilder().setSize(3).setDistance(Collections.Distance.Cosine)))
                .build();
        when(client.getCollectionInfoAsync(anyString(), any(Duration.class)))
                .thenReturn(Futures.immediateFuture(Collections.CollectionInfo.newBuilder()
                        .setConfig(Collections.CollectionConfig.newBuilder().setParams(params)).build()));
        when(client.searchAsync(any(Points.SearchPoints.class), any(Duration.class))).thenAnswer(i -> {
            Points.SearchPoints q = i.getArgument(0);
            if (q.getCollectionName().equals("legacy")) {
                return Futures.immediateFuture(List.of());
            }
            assertThat(q.getFilter())
                    .isEqualTo(QdrantKnowledgeCandidates.filter(GrowthStage.RA_HOA, KnowledgeEntry.Topic.IRRIGATION));
            assertThat(q.getVectorList()).containsExactly(1f, 0f, 0f);
            limits.add(q.getLimit());
            return Futures.immediateFuture(pages.apply(q.getLimit()));
        });
        when(rows.validate(anyList(), any(), any())).thenAnswer(i -> {
            List<GovernedKnowledgeCandidate> points = i.getArgument(0);
            assertThat(points).allSatisfy(p -> assertThat(p.pointId()).isEqualTo(validId));
            return points.isEmpty() ? List.of() : List.of(hit);
        });
        when(gates.acceptSelected(anyList())).thenAnswer(i -> i.getArgument(0));
        var adapter = new QdrantGovernedQuery(client, embedding, fp, "legacy", "doc_content");
        var runtime = mock(GovernedRetrievalRuntime.class);
        when(runtime.requireReady()).thenReturn(adapter);
        return new GovernedRetrievalService(runtime, rows, gates, new KnowledgeProperties());
    }
    Points.ScoredPoint numeric(long n) {
        return Points.ScoredPoint.newBuilder().setId(PointIdFactory.id(n)).setScore(.99f).build();
    }
    Points.ScoredPoint malformed(int n) {
        return Points.ScoredPoint.newBuilder().setId(PointId.newBuilder().setUuid("TEST-invalid-" + n)).setScore(.99f)
                .build();
    }
    Points.ScoredPoint valid() {
        return Points.ScoredPoint.newBuilder().setId(PointIdFactory.id(validId)).setScore(.8f).build();
    }

    @Test
    void mixedInvalidFullPageRefillsAndCountsRawRejectedPointsWithoutPassingThemToPg() {
        var bad = new ArrayList<Points.ScoredPoint>();
        for (int i = 0; i < 8; i++) {
            bad.add(i % 2 == 0 ? numeric(i) : malformed(i));
        }
        var next = new ArrayList<>(bad);
        next.add(valid());
        var e = new GovernedEvidence();
        var result = service(n -> n == 8 ? bad : next).search("TEST", GrowthStage.RA_HOA,
                KnowledgeEntry.Topic.IRRIGATION, e);
        assertThat(result).extracting(KnowledgeHit::id).containsExactly(ref.hitId());
        assertThat(limits).containsExactly(8L, 16L);
        assertThat(e.diagnostics()).singleElement().satisfies(d -> {
            assertThat(d.status()).isEqualTo("EXHAUSTED");
            assertThat(d.distinctPoints()).isEqualTo(9);
            assertThat(d.rejected()).isEqualTo(8);
        });
        verify(embedding, times(1)).embed("TEST");
    }
    @Test
    void allForeignFullPagesConsumeTheSameFourCall64DistinctBudget() {
        var e = new GovernedEvidence();
        var result = service(
                n -> IntStream.range(0, (int) n).mapToObj(i -> i % 2 == 0 ? numeric(i) : malformed(i)).toList())
                .search("TEST", GrowthStage.RA_HOA, KnowledgeEntry.Topic.IRRIGATION, e);
        assertThat(result).isEmpty();
        assertThat(limits).containsExactly(8L, 16L, 32L, 64L);
        assertThat(e.diagnostics()).singleElement().satisfies(d -> {
            assertThat(d.status()).isEqualTo("BUDGET_EXHAUSTED");
            assertThat(d.distinctPoints()).isEqualTo(64);
            assertThat(d.rejected()).isEqualTo(64);
        });
        verify(embedding, times(1)).embed("TEST");
    }
    @Test
    void repeatedInvalidIdsAreDeduplicatedButCannotClaimRawExhaustionEarly() {
        var e = new GovernedEvidence();
        service(n -> java.util.Collections.nCopies((int) n, numeric(1))).search("TEST", GrowthStage.RA_HOA,
                KnowledgeEntry.Topic.IRRIGATION, e);
        assertThat(limits).containsExactly(8L, 16L, 32L, 64L);
        assertThat(e.diagnostics().get(0).distinctPoints()).isEqualTo(1);
        assertThat(e.diagnostics().get(0).rejected()).isEqualTo(1);
    }
    @Test
    void missingIdsAreNeverAdmittedAndAreConservativelyChargedToTheBudget() {
        var e = new GovernedEvidence();
        service(n -> java.util.Collections.nCopies((int) n, Points.ScoredPoint.newBuilder().setScore(.99f).build()))
                .search("TEST", GrowthStage.RA_HOA, KnowledgeEntry.Topic.IRRIGATION, e);
        assertThat(limits).containsExactly(8L, 16L, 32L, 64L);
        assertThat(e.diagnostics().get(0).status()).isEqualTo("BUDGET_EXHAUSTED");
        assertThat(e.diagnostics().get(0).distinctPoints()).isEqualTo(64);
        assertThat(e.diagnostics().get(0).rejected()).isEqualTo(64);
    }
}
