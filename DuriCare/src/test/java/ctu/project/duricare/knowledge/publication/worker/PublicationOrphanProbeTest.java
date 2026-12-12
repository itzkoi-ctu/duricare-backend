package ctu.project.duricare.knowledge.publication.worker;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import ctu.project.duricare.knowledge.publication.config.PublicationConfig;
import ctu.project.duricare.knowledge.publication.dto.PublicationWork.OrphanNamespace;
import ctu.project.duricare.knowledge.publication.port.PublicationEmbeddingPort;
import ctu.project.duricare.knowledge.publication.port.PublicationVectorPort;
import ctu.project.duricare.knowledge.publication.repository.PublicationSchema;
import ctu.project.duricare.knowledge.publication.repository.PublicationWorkerStore;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PublicationOrphanProbeTest {
    private final PublicationWorkerStore store = mock(PublicationWorkerStore.class);
    private final PublicationVectorPort vector = mock(PublicationVectorPort.class);
    private final AtomicLong time = new AtomicLong();
    private final List<OrphanNamespace> hints = new ArrayList<>();
    private final PublicationConfig config = new PublicationConfig(true, true, false, false,
            "TEST-model", "TEST-fixed", 3, "duricare_governed_knowledge_v1", "duricare_knowledge");

    private OrphanNamespace hint(long value) {
        var hint = new OrphanNamespace(new UUID(0, value), new UUID(1, value), new UUID(2, value));
        hints.add(hint);
        return hint;
    }

    private PublicationWorkerService worker() {
        when(vector.fingerprint()).thenReturn(config.fingerprint());
        when(store.orphanCandidates(anySet(), nullable(UUID.class), anyInt(), anyMap())).thenAnswer(call -> {
            Set<UUID> recent = call.getArgument(0);
            UUID after = call.getArgument(1);
            int limit = call.getArgument(2);
            Map<UUID, UUID> cursors = call.getArgument(3);
            var publications = new HashSet<UUID>();
            return hints.stream().filter(h -> !recent.contains(h.runId()))
                    .filter(h -> after == null || h.publicationId().toString().compareTo(after.toString()) > 0)
                    .sorted(Comparator.comparing((OrphanNamespace h) -> h.publicationId().toString())
                            .thenComparingInt(h -> cursors.containsKey(h.publicationId())
                                    && h.runId().toString().compareTo(cursors.get(h.publicationId()).toString()) <= 0
                                            ? 1 : 0)
                            .thenComparing(h -> h.runId().toString()))
                    .filter(h -> publications.add(h.publicationId())).limit(limit).toList();
        });
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("vector", vector);
        return new PublicationWorkerService(store, config, mock(PublicationSchema.class),
                beans.getBeanProvider(PublicationEmbeddingPort.class), beans.getBeanProvider(PublicationVectorPort.class),
                new OrphanProbeWindow(time::get));
    }

    @Test
    void repeatedEmptyProbesDoNotCreateJobsOrRunDeletes() {
        var h = hint(1);
        var worker = worker();
        try {
            for (int i = 0; i < 5; i++) {
                worker.reconcile();
            }
            verify(vector, times(1)).countNamespace(h.publicationId(), h.runId());
            verify(store, never()).enqueueOrphanCleanup(any());
            verify(vector, never()).deleteNamespace(any(), any());
        } finally {
            worker.close();
        }
    }

    @Test
    void lateExternalPointsAreFoundOnTheNextHourlyProbe() {
        var h = hint(1);
        when(vector.countNamespace(h.publicationId(), h.runId())).thenReturn(0L, 1L);
        when(store.enqueueOrphanCleanup(h)).thenReturn(true);
        var worker = worker();
        try {
            worker.reconcile();
            worker.reconcile();
            time.set(TimeUnit.HOURS.toNanos(1));
            worker.reconcile();
            worker.reconcile();
            verify(vector, times(2)).countNamespace(h.publicationId(), h.runId());
            verify(store, times(1)).enqueueOrphanCleanup(h);
        } finally {
            worker.close();
        }
    }

    @Test
    void failedProbeRemainsUnknownAndCanRecoverWithoutAFalseReceipt() {
        var h = hint(1);
        when(vector.countNamespace(h.publicationId(), h.runId()))
                .thenThrow(new IllegalStateException("TEST-PRIVATE-DETAIL")).thenReturn(2L);
        var worker = worker();
        try {
            worker.reconcile();
            worker.reconcile();
            verify(store, never()).enqueueOrphanCleanup(any());
            time.set(TimeUnit.HOURS.toNanos(1));
            worker.reconcile();
            worker.reconcile();
            verify(store).enqueueOrphanCleanup(h);
        } finally {
            worker.close();
        }
    }

    @Test
    void negativeCountNeverBecomesPresenceOrSuccess() {
        var h = hint(1);
        when(vector.countNamespace(h.publicationId(), h.runId())).thenReturn(-1L);
        var worker = worker();
        try {
            worker.reconcile();
            verify(store, never()).enqueueOrphanCleanup(any());
        } finally {
            worker.close();
        }
    }

    @Test
    void oneTickProbesAtMostFourNamespacesAndAdvancesToOtherPublications() {
        for (int i = 1; i <= 5; i++) {
            hint(i);
        }
        var worker = worker();
        try {
            worker.reconcile();
            verify(vector, times(4)).countNamespace(any(), any());
            worker.reconcile();
            verify(vector, times(5)).countNamespace(any(), any());
            verify(store, never()).enqueueOrphanCleanup(any());
        } finally {
            worker.close();
        }
    }

    @Test
    void restartAllowsFreshReadButNoBlindCleanup() {
        var h = hint(1);
        var first = worker();
        try {
            first.reconcile();
        } finally {
            first.close();
        }
        var restarted = worker();
        try {
            restarted.reconcile();
            verify(vector, times(2)).countNamespace(h.publicationId(), h.runId());
            verify(store, never()).enqueueOrphanCleanup(any());
        } finally {
            restarted.close();
        }
    }

    @Test
    void emptyRunDoesNotStarveAnotherOrphanNamespaceOfTheSamePublication() {
        var first = hint(1);
        var second = new OrphanNamespace(first.publicationId(), new UUID(1, 2), new UUID(2, 2));
        hints.add(second);
        var worker = worker();
        try {
            worker.reconcile();
            worker.reconcile(); // End of publication traversal, then wrap.
            worker.reconcile();
            verify(vector).countNamespace(first.publicationId(), first.runId());
            verify(vector).countNamespace(second.publicationId(), second.runId());
            verify(store, never()).enqueueOrphanCleanup(any());
        } finally {
            worker.close();
        }
    }

    @Test
    void mismatchedProviderFingerprintPreventsEvenTheProbeRead() {
        hint(1);
        var worker = worker();
        when(vector.fingerprint()).thenReturn(null);
        try {
            worker.reconcile();
            verify(vector, never()).countNamespace(any(), any());
            verify(store, never()).enqueueOrphanCleanup(any());
        } finally {
            worker.close();
        }
    }

    @Test
    void callerTransactionCannotLeakIntoExternalProbe() {
        hint(1);
        var worker = worker();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            worker.reconcile();
            verify(vector, never()).countNamespace(any(), any());
            verify(store, never()).enqueueOrphanCleanup(any());
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
            worker.close();
        }
    }

    @Test
    void longTraversalAdvancesPast101RunsEvenAsEarlierThrottleEntriesExpire() {
        var first = hint(1);
        for (int i = 2; i <= 101; i++) {
            hints.add(new OrphanNamespace(first.publicationId(), new UUID(1, i), new UUID(2, i)));
        }
        var visited = new HashSet<UUID>();
        when(vector.countNamespace(any(), any())).thenAnswer(call -> {
            assertThat(visited.add(call.getArgument(1))).as("no starvation behind expired early probes").isTrue();
            return 0L;
        });
        var worker = worker();
        try {
            for (int i = 0; i < 101; i++) {
                worker.reconcile();
                worker.reconcile();
                time.addAndGet(TimeUnit.HOURS.toNanos(1));
            }
            assertThat(visited).hasSize(101);
            verify(store, never()).enqueueOrphanCleanup(any());
        } finally {
            worker.close();
        }
    }

    @Test
    void overlappingReconciliationCannotDoubleTheProbeBudget() throws Exception {
        var h = hint(1);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(vector.countNamespace(h.publicationId(), h.runId())).thenAnswer(call -> {
            entered.countDown();
            assertThat(release.await(3, TimeUnit.SECONDS)).isTrue();
            return 0L;
        });
        var worker = worker();
        var pool = Executors.newSingleThreadExecutor();
        try {
            var first = pool.submit(worker::reconcile);
            assertThat(entered.await(2, TimeUnit.SECONDS)).isTrue();
            worker.reconcile();
            verify(vector, times(1)).countNamespace(h.publicationId(), h.runId());
            release.countDown();
            first.get(3, TimeUnit.SECONDS);
            verify(store, times(1)).orphanCandidates(anySet(), nullable(UUID.class), anyInt(), anyMap());
        } finally {
            release.countDown();
            pool.shutdownNow();
            worker.close();
        }
    }

    @Test
    void noCandidatesMeansNoVectorRequest() {
        var worker = worker();
        try {
            worker.reconcile();
            verifyNoInteractions(vector);
            assertThat(hints).isEmpty();
        } finally {
            worker.close();
        }
    }
}
