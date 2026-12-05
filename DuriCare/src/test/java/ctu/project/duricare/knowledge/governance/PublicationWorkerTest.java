package ctu.project.duricare.knowledge.governance;

import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.scheduling.annotation.Scheduled;

import ctu.project.duricare.knowledge.publication.config.PublicationConfig;
import ctu.project.duricare.knowledge.publication.dto.PublicationDtos;
import ctu.project.duricare.knowledge.publication.port.PublicationEmbeddingPort;
import ctu.project.duricare.knowledge.publication.port.PublicationVectorPort;
import ctu.project.duricare.knowledge.publication.repository.PublicationSchema;
import ctu.project.duricare.knowledge.publication.repository.PublicationStoreTestAccess;
import ctu.project.duricare.knowledge.publication.repository.PublicationWorkerStore;
import ctu.project.duricare.knowledge.publication.service.PublicationWorkerVerification;
import ctu.project.duricare.knowledge.publication.worker.PublicationWorkerService;
import ctu.project.duricare.knowledge.publication.worker.PublicationWorkerTestAccess;

import static ctu.project.duricare.knowledge.publication.dto.PublicationWork.CollectionInfo;
import static ctu.project.duricare.knowledge.publication.dto.PublicationWork.Failure;
import static ctu.project.duricare.knowledge.publication.dto.PublicationWork.Lease;
import static ctu.project.duricare.knowledge.publication.dto.PublicationWork.Point;
import static ctu.project.duricare.knowledge.publication.service.PublicationCanonical.encode;
import static ctu.project.duricare.knowledge.publication.service.PublicationCanonical.hash;
import static ctu.project.duricare.knowledge.publication.service.PublicationCanonical.object;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.fail;
import static org.assertj.core.api.Assertions.filter;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyList;
import static org.mockito.Mockito.anyMap;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class PublicationWorkerTest {
    final PublicationDtos.Fingerprint fingerprint = new PublicationDtos.Fingerprint(1, "TEST-model", "TEST-fixed", 3,
            "COSINE", "governed");

    Lease lease() {
        UUID source = UUID.randomUUID(), revision = UUID.randomUUID(), chunk = UUID.randomUUID();
        var manifest = object("sourceId", source.toString(), "revisionId", revision.toString(), "revisionNumber", 1,
                "sourceTitle", "TEST Sầu e\u0301", "sourceUrl", null, "year", null, "edition", null, "assessedTier",
                "C", "tierPolicyVersion", "DURI-1B-v1", "chunks",
                List.of(object("chunkId", chunk.toString(), "position", 0, "chunkTitle", "TEST title", "topic",
                        "GENERAL", "stage", null, "content", "TEST exact 😀\ntext", "locator", "TEST p.1")));
        return new Lease(source, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 1, 1, 1,
                "INDEX", fingerprint, manifest, hash(encode(manifest)),
                hash("DURI-PUB-FINGERPRINT-1\n" + encode(PublicationConfig.projection(fingerprint))), List.of());
    }

    List<Point> points(Lease l) {
        return PublicationWorkerVerification.chunks(l).stream()
                .map(c -> PublicationWorkerVerification.point(l, c, new float[]{1, 0, 0})).toList();
    }

    @Test
    void heartbeatDistinguishesContentionFromLeaseLossAndFailsClosedOnDatabaseError() {
        var l = lease();
        var store = mock(PublicationWorkerStore.class);
        var worker = new PublicationWorkerService(store, null, null, null, null);
        var lost = new AtomicBoolean();
        try {
            when(store.renew(l)).thenReturn(PublicationWorkerStore.Renewal.BUSY);
            PublicationWorkerTestAccess.heartbeat(worker, l, lost);
            assertThat(lost).isFalse();
            when(store.renew(l)).thenReturn(PublicationWorkerStore.Renewal.RENEWED);
            PublicationWorkerTestAccess.heartbeat(worker, l, lost);
            assertThat(lost).isFalse();
            when(store.renew(l)).thenReturn(PublicationWorkerStore.Renewal.LOST);
            PublicationWorkerTestAccess.heartbeat(worker, l, lost);
            assertThat(lost).isTrue();
            lost.set(false);
            when(store.renew(l)).thenThrow(new IllegalStateException("TEST database unavailable"));
            PublicationWorkerTestAccess.heartbeat(worker, l, lost);
            assertThat(lost).isTrue();
            verify(store, times(4)).renew(l);
        } finally {
            worker.close();
        }
    }

    @Test
    void databaseCancellationAtCompleteKeepsStageAndSqlstateWithoutPrivateDetails() {
        var l = lease();
        var store = mock(PublicationWorkerStore.class);
        var embedding = mock(PublicationEmbeddingPort.class);
        var vector = mock(PublicationVectorPort.class);
        when(store.snapshotValid(l)).thenReturn(true);
        when(store.progress(eq(l), anyString())).thenReturn(true);
        when(embedding.fingerprint()).thenReturn(fingerprint);
        when(embedding.embed(anyString())).thenReturn(new float[]{1, 0, 0});
        when(vector.fingerprint()).thenReturn(fingerprint);
        when(vector.describe()).thenReturn(new CollectionInfo("governed", 3, "COSINE"));
        when(vector.read(eq(l.publicationId()), eq(l.runId()), anyList())).thenReturn(points(l));
        when(vector.countNamespace(l.publicationId(), l.runId())).thenReturn(1L);
        when(store.complete(eq(l), anyMap())).thenThrow(
                new QueryTimeoutException("PRIVATE_SQL_OR_CONTENT", new SQLException("PRIVATE_PASSWORD", "57014")));
        var logger = (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(PublicationWorkerService.class);
        var logs = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        logs.start();
        logger.addAppender(logs);
        var worker = worker(store, embedding, vector);
        try {
            PublicationWorkerTestAccess.execute(worker, l);
            verify(store).fail(l, "VECTOR_UNAVAILABLE", false); // Existing public error compatibility.
            var event = logs.list.stream().filter(e -> e.getFormattedMessage().contains("stage=COMPLETE")).findFirst()
                    .orElseThrow();
            assertThat(event.getFormattedMessage()).contains("sqlState=57014").doesNotContain("PRIVATE_", "TEST exact");
            assertThat(event.getThrowableProxy()).isNull();
            assertThat(Arrays.toString(event.getArgumentArray())).doesNotContain("PRIVATE_");
        } finally {
            worker.close();
            logger.detachAppender(logs);
            logs.stop();
        }
    }

    @Test
    void heartbeatDatabaseErrorIdentifiesLeaseFailureWithoutRawException() {
        var l = lease();
        var store = mock(PublicationWorkerStore.class);
        when(store.renew(l))
                .thenThrow(new QueryTimeoutException("PRIVATE_SQL", new SQLException("PRIVATE_TOKEN", "57014")));
        var logger = (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(PublicationWorkerService.class);
        var logs = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        logs.start();
        logger.addAppender(logs);
        var worker = worker(store, null, null);
        try {
            var lost = new AtomicBoolean();
            PublicationWorkerTestAccess.heartbeat(worker, l, lost);
            assertThat(lost).isTrue();
            var event = logs.list.stream().filter(e -> e.getFormattedMessage().contains("stage=HEARTBEAT")).findFirst()
                    .orElseThrow();
            assertThat(event.getFormattedMessage()).contains("sqlState=57014", "code=LEASE_RENEWAL_FAILED")
                    .doesNotContain("PRIVATE_");
            assertThat(event.getThrowableProxy()).isNull();
        } finally {
            worker.close();
            logger.detachAppender(logs);
            logs.stop();
        }
    }

    @Test
    void stablePointIdsAreRunAndPublicationScopedWithDefensiveVectors() {
        var l = lease();
        var p = points(l).get(0);
        var c = UUID.fromString(p.payload().get("chunkId").toString());
        assertThat(p.id()).isEqualTo(PublicationWorkerVerification.pointId(l.publicationId(), l.runId(), c));
        assertThat(p.id()).isNotEqualTo(PublicationWorkerVerification.pointId(l.publicationId(), UUID.randomUUID(), c));
        assertThat(p.id()).isNotEqualTo(PublicationWorkerVerification.pointId(UUID.randomUUID(), l.runId(), c));
        p.vector()[0] = 99;
        assertThat(p.vector()[0]).isEqualTo(1);
        assertThatThrownBy(() -> p.payload().put("secret", "TEST")).isInstanceOf(UnsupportedOperationException.class);
        assertThat(p.payload()).doesNotContainKeys("originalExcerpt", "authors", "reviewerUserId", "reason",
                "evidenceReference");
        assertThat(p.payload()).containsKeys("stage", "sourceUrl");
        assertThat(p.payload().get("stage")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "extra", "duplicate", "id", "hash", "private", "metadata", "dimension", "nan",
            "infinity", "count"})
    void fullReadbackRejectsPartialWrongExtraOrPrivateData(String fault) {
        var l = lease();
        var expected = points(l);
        var p = expected.get(0);
        var actual = new ArrayList<>(expected);
        long count = 1;
        switch (fault) {
            case "missing" -> actual.clear();
            case "extra", "duplicate" -> actual.add(p);
            case "id" -> actual.set(0, new Point(UUID.randomUUID(), p.payload(), p.vector()));
            case "hash", "private", "metadata" -> {
                var payload = new LinkedHashMap<>(p.payload());
                payload.put(
                        fault.equals("hash") ? "contentHash" : fault.equals("private") ? "originalExcerpt" : "stage",
                        "TEST tampered");
                actual.set(0, new Point(p.id(), payload, p.vector()));
            }
            case "dimension" -> actual.set(0, new Point(p.id(), p.payload(), new float[]{1, 2}));
            case "nan" -> actual.set(0, new Point(p.id(), p.payload(), new float[]{Float.NaN, 0, 0}));
            case "infinity" ->
                actual.set(0, new Point(p.id(), p.payload(), new float[]{Float.POSITIVE_INFINITY, 0, 0}));
            case "count" -> count = 2;
        }
        long total = count;
        assertThatThrownBy(() -> PublicationWorkerVerification.verify(l, expected, actual, total))
                .isInstanceOfSatisfying(Failure.class, f -> {
                    assertThat(f.permanent()).isTrue();
                    assertThat(f.code()).isEqualTo("MANIFEST_MISMATCH");
                });
    }

    @Test
    void exactReadbackSealsApprovedReceiptWithoutRawVectorsOrPrivateFields() {
        var l = lease();
        var expected = points(l);
        var receipt = PublicationWorkerVerification.verify(l, expected, expected, 1);
        assertThat(receipt.keySet()).containsExactly("kind", "publicationId", "jobId", "runId", "fence", "manifestHash",
                "fingerprintHash", "points");
        assertThat(encode(receipt)).doesNotContain("TEST exact", "vector", "leaseOwner", "authors");
        assertThat(hash("DURI-PUB-RECEIPT-1\n" + encode(receipt))).hasSize(64);
        assertThat(List.of(PublicationStoreTestAccess.backoff(1), PublicationStoreTestAccess.backoff(2),
                PublicationStoreTestAccess.backoff(3), PublicationStoreTestAccess.backoff(4)))
                .containsExactly(30, 60, 120, 240);
    }

    PublicationWorkerService worker(PublicationWorkerStore store, PublicationEmbeddingPort e, PublicationVectorPort v) {
        var beans = new DefaultListableBeanFactory();
        if (e != null) {
            beans.registerSingleton("embedding", e);
        }
        if (v != null) {
            beans.registerSingleton("vector", v);
        }
        return new PublicationWorkerService(store,
                new PublicationConfig(true, true, false, false, "TEST-model", "TEST-fixed", 3, "governed", "legacy"),
                mock(PublicationSchema.class), beans.getBeanProvider(PublicationEmbeddingPort.class),
                beans.getBeanProvider(PublicationVectorPort.class));
    }

    @Test
    void startupRequiresExplicitProviderBindingsWithoutInvokingAnyNetwork() {
        try (var ignored = new CloseableWorker(worker(mock(PublicationWorkerStore.class), null, null))) {
            assertThatThrownBy(ignored.value::afterPropertiesSet).hasMessageContaining("BINDINGS_NOT_READY");
        }
        var e = mock(PublicationEmbeddingPort.class);
        var v = mock(PublicationVectorPort.class);
        when(e.fingerprint()).thenReturn(fingerprint);
        when(v.fingerprint()).thenReturn(fingerprint);
        var w = worker(mock(PublicationWorkerStore.class), e, v);
        try {
            w.afterPropertiesSet();
            verify(e).fingerprint();
            verify(v).fingerprint();
            verifyNoMoreInteractions(e, v);
        } finally {
            w.close();
        }
    }

    @Test
    void actualDeadlineCancelsHungEmbeddingAndRecordsOnlyControlledTimeout() throws Exception {
        var store = mock(PublicationWorkerStore.class);
        var e = mock(PublicationEmbeddingPort.class);
        var v = mock(PublicationVectorPort.class);
        var l = lease();
        when(store.snapshotValid(l)).thenReturn(true);
        when(store.progress(eq(l), anyString())).thenReturn(true);
        when(store.renew(l)).thenReturn(PublicationWorkerStore.Renewal.RENEWED); // Keep this deadline fixture's lease valid at the30s heartbeat boundary.
        when(e.fingerprint()).thenReturn(fingerprint);
        when(v.fingerprint()).thenReturn(fingerprint);
        when(v.describe()).thenReturn(new CollectionInfo("governed", 3, "COSINE"));
        var interrupted = new CountDownLatch(1);
        when(e.embed(anyString())).thenAnswer(invocation -> {
            try {
                new CountDownLatch(1).await();
                return null;
            } catch (InterruptedException failure) {
                interrupted.countDown();
                throw failure;
            }
        });
        var w = worker(store, e, v);
        try {
            Assertions.assertTimeoutPreemptively(Duration.ofSeconds(36),
                    () -> PublicationWorkerTestAccess.execute(w, l));
            assertThat(interrupted.await(2, TimeUnit.SECONDS)).isTrue();
            verify(store).fail(l, "EMBEDDING_TIMEOUT", false);
            verify(store, never()).complete(any(), any());
            verify(v, never()).upsert(any(), any(), any());
        } finally {
            w.close();
        }
    }

    @Test
    void fingerprintMismatchFailsBeforeEmbeddingAndVectorWrites() {
        var store = mock(PublicationWorkerStore.class);
        var e = mock(PublicationEmbeddingPort.class);
        var v = mock(PublicationVectorPort.class);
        var l = lease();
        var w = worker(store, e, v);
        try {
            PublicationWorkerTestAccess.execute(w, l);
            verify(store).fail(l, "FINGERPRINT_MISMATCH", true);
            verify(e, never()).embed(anyString());
            verify(v, never()).describe();
            verify(v, never()).upsert(any(), any(), any());
        } finally {
            w.close();
        }
    }

    record CloseableWorker(PublicationWorkerService value) implements AutoCloseable {
        public void close() {
            value.close();
        }
    }

    @Test
    void readyEventStartsDedicatedPollAndReconciliationWithoutDuplicateSchedulesOrStartupNetwork() throws Exception {
        var store = mock(PublicationWorkerStore.class);
        var e = mock(PublicationEmbeddingPort.class);
        var v = mock(PublicationVectorPort.class);
        when(e.fingerprint()).thenReturn(fingerprint);
        when(v.fingerprint()).thenReturn(fingerprint);
        var w = worker(store, e, v);
        var poll = PublicationWorkerService.class.getDeclaredField("poller");
        var reconcile = PublicationWorkerService.class.getDeclaredField("reconciler");
        poll.setAccessible(true);
        reconcile.setAccessible(true);
        var p = (ScheduledThreadPoolExecutor) poll.get(w);
        var r = (ScheduledThreadPoolExecutor) reconcile.get(w);
        try {
            w.afterPropertiesSet();
            assertThat(p.getQueue()).isEmpty();
            assertThat(r.getQueue()).isEmpty();
            w.start();
            w.start();
            assertThat(p).isNotSameAs(r);
            assertThat(p.getQueue()).hasSize(1);
            assertThat(r.getQueue()).hasSize(1);
            verifyNoInteractions(store);
            verify(e).fingerprint();
            verify(v).fingerprint();
            verifyNoMoreInteractions(e, v);
            assertThat(Arrays.stream(PublicationWorkerService.class.getDeclaredMethods())
                    .noneMatch(m -> m.isAnnotationPresent(Scheduled.class))).isTrue();
        } finally {
            w.close();
        }
        assertThat(p.isShutdown()).isTrue();
        assertThat(r.isShutdown()).isTrue();
    }
}
