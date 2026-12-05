package ctu.project.duricare.knowledge.governance;

import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

import com.google.common.util.concurrent.Futures;
import io.grpc.Status;
import io.qdrant.client.PointIdFactory;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.grpc.Collections;
import io.qdrant.client.grpc.Points;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;

import ctu.project.duricare.knowledge.publication.client.PublicationVectorTestAccess;
import ctu.project.duricare.knowledge.publication.client.QdrantPublicationVector;
import ctu.project.duricare.knowledge.publication.client.SpringAiPublicationEmbedding;
import ctu.project.duricare.knowledge.publication.dto.PublicationWork;
import ctu.project.duricare.knowledge.publication.service.PublicationWorkerVerification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.filter;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class PublicationProviderAdaptersTest {
    final PublicationWorkerTest fixture = new PublicationWorkerTest();

    @Test
    void vectorTransportDiagnosticsKeepOnlyOperationAndStatusWithoutRawCause() {
        var client = mock(QdrantClient.class);
        var adapter = new QdrantPublicationVector(client, fixture.fingerprint, "legacy");
        var l = fixture.lease();
        var logger = (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(QdrantPublicationVector.class);
        var events = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        events.start();
        logger.addAppender(events);
        try {
            for (var status : List.of(Status.UNAVAILABLE, Status.DEADLINE_EXCEEDED, Status.RESOURCE_EXHAUSTED)) {
                when(client.retrieveAsync(any(Points.GetPoints.class), any(Duration.class)))
                        .thenReturn(Futures.immediateFailedFuture(
                                status.withDescription("TEST_PRIVATE_ENDPOINT_KEY_CONTENT").asRuntimeException()));
                assertThatThrownBy(() -> adapter.read(l.publicationId(), l.runId(), List.of(UUID.randomUUID())))
                        .isInstanceOf(PublicationWork.Failure.class).hasMessage("VECTOR_UNAVAILABLE").hasNoCause();
                var event = events.list.get(events.list.size() - 1);
                assertThat(event.getFormattedMessage())
                        .isEqualTo("Publication vector unavailable operation=READ status=" + status.getCode().name());
                assertThat(event.getThrowableProxy()).isNull();
                assertThat(Arrays.toString(event.getArgumentArray())).doesNotContain("TEST_PRIVATE");
            }
            verify(client, times(3)).retrieveAsync(any(Points.GetPoints.class), eq(Duration.ofSeconds(30)));
            verifyNoMoreInteractions(client);
        } finally {
            logger.detachAppender(events);
            events.stop();
        }
    }

    @Test
    void embeddingUsesExactSpringAiStringWithoutPrivateMetadataOrStartupCalls() {
        var model = mock(EmbeddingModel.class);
        var adapter = new SpringAiPublicationEmbedding(model, fixture.fingerprint);
        verifyNoInteractions(model);
        String text = "TEST Sầu e\u0301\n😀";
        when(model.embed(text)).thenReturn(new float[]{1, 0, 0});
        assertThat(adapter.embed(text)).containsExactly(1, 0, 0);
        verify(model).embed(text);
        verifyNoMoreInteractions(model);
        when(model.embed("TEST wrong dimension")).thenReturn(new float[]{1});
        assertThatThrownBy(() -> adapter.embed("TEST wrong dimension")).isInstanceOf(PublicationWork.Failure.class);
    }

    @Test
    void nativeQdrantCallsAreBoundedScopedAndNeverProvisionOrClearLegacy() {
        var client = mock(QdrantClient.class);
        var adapter = new QdrantPublicationVector(client, fixture.fingerprint, "legacy");
        verifyNoInteractions(client);
        var l = fixture.lease();
        var points = fixture.points(l);
        var p = points.get(0);
        Duration deadline = Duration.ofSeconds(30);
        var config = Collections.CollectionParams.newBuilder()
                .setVectorsConfig(Collections.VectorsConfig.newBuilder().setParams(
                        Collections.VectorParams.newBuilder().setSize(3).setDistance(Collections.Distance.Cosine)))
                .build();
        when(client.getCollectionInfoAsync("governed", deadline))
                .thenReturn(Futures.immediateFuture(Collections.CollectionInfo.newBuilder()
                        .setConfig(Collections.CollectionConfig.newBuilder().setParams(config)).build()));
        assertThat(adapter.describe()).isEqualTo(new PublicationWork.CollectionInfo("governed", 3, "COSINE"));
        when(client.upsertAsync(any(Points.UpsertPoints.class), eq(deadline)))
                .thenReturn(Futures.immediateFuture(Points.UpdateResult.getDefaultInstance()));
        adapter.upsert(l.publicationId(), l.runId(), points);
        var upsert = ArgumentCaptor.forClass(Points.UpsertPoints.class);
        verify(client).upsertAsync(upsert.capture(), eq(deadline));
        assertThat(upsert.getValue().getCollectionName()).isEqualTo("governed");
        assertThat(upsert.getValue().getWait()).isTrue();
        var payload = upsert.getValue().getPoints(0).getPayloadMap();
        assertThat(payload.get("stage").hasNullValue()).isTrue();
        assertThat(payload.get("sourceUrl").hasNullValue()).isTrue();
        var returned = Points.RetrievedPoint.newBuilder().setId(PointIdFactory.id(p.id())).putAllPayload(payload)
                .setVectors(
                        Points.VectorsOutput.newBuilder()
                                .setVector(Points.VectorOutput.newBuilder()
                                        .setDense(Points.DenseVector.newBuilder().addData(1).addData(0).addData(0))))
                .build();
        when(client.retrieveAsync(any(Points.GetPoints.class), eq(deadline)))
                .thenReturn(Futures.immediateFuture(List.of(returned)));
        var actual = adapter.read(l.publicationId(), l.runId(), List.of(p.id()));
        assertThat(actual).hasSize(1);
        assertThat(PublicationWorkerVerification.verify(l, points, actual, 1).get("kind")).isEqualTo("INDEX");
        var get = ArgumentCaptor.forClass(Points.GetPoints.class);
        verify(client).retrieveAsync(get.capture(), eq(deadline));
        assertThat(get.getValue().getWithVectors().getEnable()).isTrue();
        assertThat(get.getValue().getIdsList()).containsExactly(PointIdFactory.id(p.id()));
        var filter = PublicationVectorTestAccess.namespace(l.publicationId(), l.runId());
        assertThat(filter.getMustCount()).isEqualTo(2);
        when(client.countAsync("governed", filter, true, deadline)).thenReturn(Futures.immediateFuture(1L));
        assertThat(adapter.countNamespace(l.publicationId(), l.runId())).isEqualTo(1);
        when(client.deleteAsync(any(Points.DeletePoints.class), eq(deadline)))
                .thenReturn(Futures.immediateFuture(Points.UpdateResult.getDefaultInstance()));
        adapter.deleteNamespace(l.publicationId(), l.runId());
        var deletion = ArgumentCaptor.forClass(Points.DeletePoints.class);
        verify(client).deleteAsync(deletion.capture(), eq(deadline));
        assertThat(deletion.getValue().getCollectionName()).isEqualTo("governed");
        assertThat(deletion.getValue().getPoints().getFilter()).isEqualTo(filter);
        assertThat(deletion.getValue().getWait()).isTrue();
        verify(client).getCollectionInfoAsync("governed", deadline);
        verify(client).countAsync("governed", filter, true, deadline);
        verifyNoMoreInteractions(client);
    }

    @Test
    void bindingPrivacyDimensionAndNamedVectorMismatchDenyBeforeUnsafeWrite() {
        var client = mock(QdrantClient.class);
        assertThatThrownBy(() -> new QdrantPublicationVector(client, fixture.fingerprint, "governed"))
                .isInstanceOf(PublicationWork.Failure.class);
        var adapter = new QdrantPublicationVector(client, fixture.fingerprint, "legacy");
        var l = fixture.lease();
        var p = fixture.points(l).get(0);
        var payload = new LinkedHashMap<>(p.payload());
        payload.put("reason", "TEST PRIVATE");
        assertThatThrownBy(() -> adapter.upsert(l.publicationId(), l.runId(),
                List.of(new PublicationWork.Point(p.id(), payload, p.vector()))))
                .isInstanceOf(PublicationWork.Failure.class);
        verifyNoInteractions(client);
        var config = Collections.CollectionParams.newBuilder()
                .setVectorsConfig(Collections.VectorsConfig.newBuilder().setParams(
                        Collections.VectorParams.newBuilder().setSize(9).setDistance(Collections.Distance.Dot)))
                .build();
        when(client.getCollectionInfoAsync(anyString(), any()))
                .thenReturn(Futures.immediateFuture(Collections.CollectionInfo.newBuilder()
                        .setConfig(Collections.CollectionConfig.newBuilder().setParams(config)).build()));
        assertThatThrownBy(adapter::describe).isInstanceOf(PublicationWork.Failure.class);
    }
}
