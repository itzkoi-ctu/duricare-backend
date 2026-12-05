package ctu.project.duricare.knowledge.governance;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import io.qdrant.client.PointIdFactory;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.QdrantGrpcClient;
import io.qdrant.client.ValueFactory;
import io.qdrant.client.VectorsFactory;
import io.qdrant.client.grpc.Collections;
import io.qdrant.client.grpc.JsonWithInt.Value;
import io.qdrant.client.grpc.Points;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.document.Document;

import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.knowledge.publication.client.QdrantPublicationVector;
import ctu.project.duricare.knowledge.publication.config.PublicationConfig;
import ctu.project.duricare.knowledge.publication.dto.PublicationDtos;
import ctu.project.duricare.knowledge.publication.port.PublicationEmbeddingPort;
import ctu.project.duricare.knowledge.publication.service.PublicationCanonical;
import ctu.project.duricare.knowledge.publication.service.PublicationWorkerVerification;
import ctu.project.duricare.knowledge.retrieval.client.QdrantGovernedQuery;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;

import static ctu.project.duricare.knowledge.publication.dto.PublicationWork.CollectionInfo;
import static ctu.project.duricare.knowledge.publication.dto.PublicationWork.Failure;
import static ctu.project.duricare.knowledge.publication.dto.PublicationWork.Lease;
import static ctu.project.duricare.knowledge.publication.dto.PublicationWork.Point;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.filter;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.startsWith;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Local native Qdrant fixture. Collection administration belongs only to the
 * test fixture, never the adapters or their Spring startup. */
class PublicationDisposableQdrantTest {
    QdrantClient client;
    String legacy, governed;
    final List<String> owned = new ArrayList<>();
    final PublicationWorkerTest data = new PublicationWorkerTest();
    @BeforeEach
    void connect() throws Exception {
        Assumptions.assumeTrue("true".equals(System.getenv("RAG_BIND_DISPOSABLE_QDRANT")),
                "Explicit disposable Qdrant fixture not configured");
        assertThat(System.getenv("RAG_BIND_QDRANT_HOST")).isEqualTo("127.0.0.1");
        // Each approved task uses its own owned disposable target. Preserve the
        // original binding-fixture port and permit the explicit 05C fixture.
        String port = System.getenv("RAG_BIND_QDRANT_GRPC_PORT");
        assertThat(port).isIn("56334", "56374");
        client = new QdrantClient(QdrantGrpcClient.newBuilder("127.0.0.1", Integer.parseInt(port), false).build());
        legacy = create(3, Collections.Distance.Cosine);
        governed = create(3, Collections.Distance.Cosine);
    }
    @AfterEach
    void close() throws Exception {
        if (client == null) {
            return;
        }
        try {
            for (String name : owned) {
                assertThat(name).startsWith("test_ragbind_");
                client.deleteCollectionAsync(name).get(10, TimeUnit.SECONDS);
            }
        } finally {
            client.close();
        }
    }
    String create(int dimension, Collections.Distance distance) throws Exception {
        String name = "test_ragbind_" + UUID.randomUUID().toString().replace("-", "");
        owned.add(name);
        client.createCollectionAsync(name,
                Collections.VectorParams.newBuilder().setSize(dimension).setDistance(distance).build())
                .get(10, TimeUnit.SECONDS);
        return name;
    }
    PublicationDtos.Fingerprint fp(String collection) {
        return new PublicationDtos.Fingerprint(1, "TEST-model", "TEST-fixed", 3, "COSINE", collection);
    }
    Lease lease(UUID publication, UUID run) {
        var l = data.lease();
        var f = fp(governed);
        return new Lease(l.sourceId(), publication, l.jobId(), run, l.owner(), 1, 1, 1, "INDEX", f, l.manifest(),
                l.manifestHash(),
                PublicationCanonical.hash(
                        "DURI-PUB-FINGERPRINT-1\n" + PublicationCanonical.encode(PublicationConfig.projection(f))),
                List.of());
    }
    void seedLegacy(UUID id) throws Exception {
        var payload = new HashMap<String, Value>();
        payload.put("doc_content", ValueFactory.value("TEST LEGACY SENTINEL"));
        payload.put("stage", ValueFactory.nullValue());
        payload.put("topic", ValueFactory.value("GENERAL"));
        client.upsertAsync(legacy,
                List.of(Points.PointStruct.newBuilder().setId(PointIdFactory.id(id))
                        .setVectors(VectorsFactory.vectors(1, 0, 0)).putAllPayload(payload).build()))
                .get(10, TimeUnit.SECONDS);
    }
    @ParameterizedTest
    @ValueSource(ints = {12, 14})
    void productionSizedSyntheticBatchesReadBackExactly(int size) throws Exception {
        String collection = create(3072, Collections.Distance.Cosine);
        var fingerprint = new PublicationDtos.Fingerprint(1, "TEST-model", "TEST-fixed", 3072, "COSINE", collection);
        var adapter = new QdrantPublicationVector(client, fingerprint, legacy);
        UUID publication = UUID.randomUUID(), run = UUID.randomUUID();
        var points = new ArrayList<Point>();
        for (int i = 0; i < size; i++) {
            var l = data.lease();
            var chunk = new LinkedHashMap<String, Object>(PublicationWorkerVerification.chunks(l).get(0));
            chunk.put("content", "TEST synthetic content " + i + " x".repeat(6000));
            var batchLease = new Lease(l.sourceId(), publication, l.jobId(), run, l.owner(), 1, 1, 1, "INDEX",
                    fingerprint, l.manifest(), l.manifestHash(), l.fingerprintHash(), List.of());
            float[] vector = new float[3072];
            vector[i] = 1;
            points.add(PublicationWorkerVerification.point(batchLease, chunk, vector));
        }
        assertThat(adapter.describe().dimension()).isEqualTo(3072);
        adapter.upsert(publication, run, points);
        var read = adapter.read(publication, run, points.stream().map(Point::id).toList());
        assertThat(adapter.countNamespace(publication, run)).isEqualTo(size);
        assertThat(read).hasSize(size);
        for (var expected : points) {
            var actual = read.stream().filter(x -> x.id().equals(expected.id())).findFirst().orElseThrow();
            assertThat(PublicationWorkerVerification.equivalent(expected.payload(), actual.payload())).isTrue();
            assertThat(actual.vector()).containsExactly(expected.vector());
        }
        assertThat(adapter.countNamespace(publication, UUID.randomUUID())).isZero();
    }

    @Test
    void nativeLifecycleAndQueryPreserveOtherNamespacesAndLegacy() throws Exception {
        UUID legacyId = UUID.randomUUID();
        seedLegacy(legacyId);
        var legacyBefore = client.retrieveAsync(legacy, List.of(PointIdFactory.id(legacyId)), true, true, null).get(10,
                TimeUnit.SECONDS);
        var target = lease(UUID.randomUUID(), UUID.randomUUID());
        var otherRun = lease(target.publicationId(), UUID.randomUUID());
        var otherPub = lease(UUID.randomUUID(), UUID.randomUUID());
        var adapter = new QdrantPublicationVector(client, fp(governed), legacy);
        assertThat(adapter.describe()).isEqualTo(new CollectionInfo(governed, 3, "COSINE"));
        for (var l : List.of(target, otherRun, otherPub)) {
            adapter.upsert(l.publicationId(), l.runId(), data.points(l));
        }
        var expected = data.points(target);
        var actual = adapter.read(target.publicationId(), target.runId(), expected.stream().map(Point::id).toList());
        assertThat(PublicationWorkerVerification
                .verify(target, expected, actual, adapter.countNamespace(target.publicationId(), target.runId()))
                .get("kind")).isEqualTo("INDEX");
        var embedding = mock(PublicationEmbeddingPort.class);
        when(embedding.fingerprint()).thenReturn(fp(governed));
        when(embedding.embed("TEST query")).thenReturn(new float[]{1, 0, 0});
        var query = new QdrantGovernedQuery(client, embedding, fp(governed), legacy, "doc_content");
        float[] v = query.embed("TEST query");
        assertThat(query.legacy(v, GrowthStage.PHAT_TRIEN_TRAI, KnowledgeEntry.Topic.GENERAL, 8)).hasSize(1).first()
                .extracting(Document::getText).isEqualTo("TEST LEGACY SENTINEL");
        assertThat(query.governedPage(v, GrowthStage.PHAT_TRIEN_TRAI, KnowledgeEntry.Topic.GENERAL, 8).points())
                .hasSize(3);
        assertThat(query.governedPage(v, GrowthStage.PHAT_TRIEN_TRAI, KnowledgeEntry.Topic.IRRIGATION, 8).points())
                .isEmpty();
        verify(embedding).embed("TEST query");
        var untouched = adapter.read(otherRun.publicationId(), otherRun.runId(),
                data.points(otherRun).stream().map(Point::id).toList());
        adapter.deleteNamespace(target.publicationId(), target.runId());
        assertThat(adapter.countNamespace(target.publicationId(), target.runId())).isZero();
        assertThat(adapter.countNamespace(otherRun.publicationId(), otherRun.runId())).isEqualTo(1);
        assertThat(adapter.countNamespace(otherPub.publicationId(), otherPub.runId())).isEqualTo(1);
        assertThat(adapter.read(otherRun.publicationId(), otherRun.runId(), untouched.stream().map(Point::id).toList()))
                .usingRecursiveComparison().isEqualTo(untouched);
        assertThat(client.retrieveAsync(legacy, List.of(PointIdFactory.id(legacyId)), true, true, null).get(10,
                TimeUnit.SECONDS)).isEqualTo(legacyBefore);
        var out = Path.of("target/rag-bind-001");
        Files.createDirectories(out);
        Files.writeString(out.resolve("qdrant-lifecycle.json"),
                "{\"scope\":\"synthetic vectors/local Qdrant; not semantic evaluation\",\"targetAbsent\":true,\"otherNamespaces\":2,\"legacyPreserved\":true}");
    }
    @ParameterizedTest
    @ValueSource(strings = {"dimension", "metric", "named", "sparse"})
    void unsupportedCollectionShapesRejectBothAdapters(String fault) throws Exception {
        String name;
        if (fault.equals("named")) {
            name = "test_ragbind_" + UUID.randomUUID().toString().replace("-", "");
            owned.add(name);
            client.createCollectionAsync(name, Map.of("dense",
                    Collections.VectorParams.newBuilder().setSize(3).setDistance(Collections.Distance.Cosine).build()))
                    .get(10, TimeUnit.SECONDS);
        } else if (fault.equals("sparse")) {
            name = "test_ragbind_" + UUID.randomUUID().toString().replace("-", "");
            owned.add(name);
            client.createCollectionAsync(Collections.CreateCollection.newBuilder().setCollectionName(name)
                    .setVectorsConfig(Collections.VectorsConfig.newBuilder().setParams(
                            Collections.VectorParams.newBuilder().setSize(3).setDistance(Collections.Distance.Cosine)))
                    .setSparseVectorsConfig(Collections.SparseVectorConfig.newBuilder().putMap("sparse",
                            Collections.SparseVectorParams.getDefaultInstance()))
                    .build()).get(10, TimeUnit.SECONDS);
        } else {
            name = create(fault.equals("dimension") ? 4 : 3,
                    fault.equals("metric") ? Collections.Distance.Dot : Collections.Distance.Cosine);
        }
        var adapter = new QdrantPublicationVector(client, fp(name), legacy);
        assertThatThrownBy(adapter::describe).isInstanceOf(Failure.class);
        var embedding = mock(PublicationEmbeddingPort.class);
        when(embedding.fingerprint()).thenReturn(fp(name));
        var query = new QdrantGovernedQuery(client, embedding, fp(name), legacy, "doc_content");
        assertThatThrownBy(() -> query.governedPage(new float[]{1, 0, 0}, null, null, 8))
                .isInstanceOf(IllegalStateException.class);
    }
    @Test
    void foreignMalformedPayloadCannotPassWorkerReadback() throws Exception {
        var l = lease(UUID.randomUUID(), UUID.randomUUID());
        var p = data.points(l).get(0);
        client.upsertAsync(governed,
                List.of(Points.PointStruct.newBuilder().setId(PointIdFactory.id(p.id()))
                        .setVectors(VectorsFactory.vectors(1, 0, 0))
                        .putPayload("publicationId", ValueFactory.value(l.publicationId().toString()))
                        .putPayload("indexRunId", ValueFactory.value(UUID.randomUUID().toString())).build()))
                .get(10, TimeUnit.SECONDS);
        assertThatThrownBy(() -> new QdrantPublicationVector(client, fp(governed), legacy).read(l.publicationId(),
                l.runId(), List.of(p.id()))).isInstanceOf(Failure.class);
    }
}
