package ctu.project.duricare.telemetry.iotlab;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import ctu.project.duricare.telemetry.iotlab.client.IotLabClient;
import ctu.project.duricare.telemetry.iotlab.client.IotLabClient.Observation;
import ctu.project.duricare.telemetry.iotlab.client.IotLabClient.Page;
import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;
import ctu.project.duricare.telemetry.iotlab.dto.IotLabRunTrigger;
import ctu.project.duricare.telemetry.iotlab.dto.IotLabStats;
import ctu.project.duricare.telemetry.iotlab.dto.IotLabTimeWindow;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabMappingProgress;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabStreamMapping;
import ctu.project.duricare.telemetry.iotlab.exception.IotLabException;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabMappingProgressRepository;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabStreamMappingRepository;
import ctu.project.duricare.telemetry.iotlab.service.IIotLabAlertService;
import ctu.project.duricare.telemetry.iotlab.service.IIotLabIngestService;
import ctu.project.duricare.telemetry.iotlab.service.IIotLabRunLogService;
import ctu.project.duricare.telemetry.iotlab.service.IotLabExecutionGate;
import ctu.project.duricare.telemetry.iotlab.service.IotLabIngestService;
import ctu.project.duricare.telemetry.iotlab.worker.IotLabPoller;

import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.MutableClock;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.NOW;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.client;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.mapping;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.progressRepository;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.properties;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.row;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.fail;
import static org.assertj.core.api.Assertions.filter;
import static org.assertj.core.api.Assertions.from;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.anyList;
import static org.mockito.Mockito.argThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.isNotNull;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class IotLabPollerTest {
    final IotLabProperties p = properties("http://TEST.invalid");
    final IotLabClient client = mock(IotLabClient.class);
    final IIotLabIngestService ingest = mock(IIotLabIngestService.class);
    final IotLabStreamMappingRepository mappings = mock(IotLabStreamMappingRepository.class);
    final MutableClock clock = new MutableClock();
    final IotLabExecutionGate gate = new IotLabExecutionGate();
    final Map<Long, IotLabMappingProgress> states = new HashMap<>();
    final IotLabMappingProgressRepository progress = progressRepository(states);
    final IIotLabAlertService alertEvaluation = mock(IIotLabAlertService.class);
    final IIotLabRunLogService runLog = mock(IIotLabRunLogService.class);
    final IotLabPoller poller = new IotLabPoller(p, client, ingest, mappings, gate, clock, progress, runLog,
            alertEvaluation);
    final IotLabStreamMapping mapping = mapping(104);

    @BeforeEach
    void setup() {
        // Existing pagination tests use empty responses as success; their known cadence exceeds the window.
        for (long id : new long[]{104, 105}) {
            var state = IotLabMappingProgress.fresh(id);
            state.setObservedCadenceMillis(Duration.ofDays(30).toMillis());
            states.put(id, state);
        }
        when(mappings.findByEnabledTrueOrderByStreamIdAsc()).thenReturn(List.of(mapping));
        when(mappings.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        when(ingest.ingest(any(), any())).thenReturn(new IotLabIngestService.Result(new IotLabStats(), null));
    }

    @Test
    void alertEvaluationRunsOnlyAfterCompleteWindowAndCommittedProgress() {
        p.setEvaluateAlerts(true);
        when(client.fetchObservations(anyList(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new Page(1, List.of(row("TEST-newest", "35 °C", NOW.minusSeconds(10))), null));
        when(ingest.ingest(any(), any()))
                .thenReturn(new IotLabIngestService.Result(new IotLabStats(), NOW.minusSeconds(10), "TEST-newest"));
        poller.synchronize(1);
        var order = inOrder(mappings, progress, alertEvaluation);
        order.verify(mappings, atLeastOnce()).saveAndFlush(mapping);
        order.verify(progress, atLeastOnce()).saveAndFlush(any());
        order.verify(alertEvaluation).evaluate(mapping, "TEST-newest");
        assertThat(mapping.getPendingFrom()).isNull();
    }

    @Test
    void incompleteWindowCannotEvaluateEvenItsFreshSavedReading() {
        p.setMaxPagesPerRun(1);
        p.setPageSize(1);
        when(client.fetchObservations(anyList(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new Page(2, List.of(row("TEST-newest", "35 °C", NOW.minusSeconds(10))), null));
        when(ingest.ingest(any(), any()))
                .thenReturn(new IotLabIngestService.Result(new IotLabStats(), NOW.minusSeconds(10), "TEST-newest"));
        poller.synchronize(1);
        verifyNoInteractions(alertEvaluation);
    }

    private void empty() {
        when(client.fetchObservations(anyList(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new Page(0, List.of(), null));
    }

    @Test
    void triggerTaggingDistinguishesScheduledAndManualRuns() {
        empty();
        poller.scheduledSync();
        verify(runLog).begin(NOW, IotLabRunTrigger.SCHEDULED);
        var run = poller.synchronize(1);
        verify(runLog).begin(NOW, IotLabRunTrigger.MANUAL);
        assertThat(run.trigger()).isEqualTo(IotLabRunTrigger.MANUAL);
        assertThat(run.durationMs()).isZero();
    }

    @Test
    void disabledDoesNotScheduleOrAuthenticate() {
        p.setEnabled(false);
        poller.scheduledSync();
        assertThat(poller.synchronize(3).outcome()).isEqualTo("DISABLED");
        verifyNoInteractions(client, mappings, ingest);
    }

    @Test
    void firstRunUsesThreeDaysAndEmptySuccessDoesNotInventMeasurementCheckpoint() {
        empty();
        var run = poller.synchronize(null);
        verify(client).fetchObservations(List.of(104L), NOW.minus(Duration.ofDays(3)), NOW, 90, 0);
        assertThat(run.outcome()).isEqualTo("COMPLETED");
        assertThat(mapping.getLastResultTime()).isNull();
        assertThat(mapping.getLastSuccessAt()).isEqualTo(NOW);
        assertThat(mapping.getPendingFrom()).isNull();
    }

    @Test
    void overlapUsesIndependentCheckpointAndManualBackfillUsesExplicitDays() {
        empty();
        mapping.setLastResultTime(NOW.minusSeconds(300));
        poller.synchronize(null);
        verify(client).fetchObservations(List.of(104L), NOW.minusSeconds(2700), NOW, 90, 0);
        poller.synchronize(7);
        verify(client).fetchObservations(List.of(104L), NOW.minus(Duration.ofDays(7)), NOW, 90, 0);
    }

    @Test
    void paginationHasFixedRunStartAccurateCountsAndDeduplicatesAcrossPages() {
        p.setPageSize(2);
        var a = row("TEST-a", "1 °C", NOW.minusSeconds(10));
        var b = row("TEST-b", "2 °C", NOW.minusSeconds(20));
        var c = row("TEST-c", "3 °C", NOW.minusSeconds(30));
        when(client.fetchObservations(anyList(), any(), any(), eq(2), eq(0))).thenAnswer(i -> {
            clock.now = NOW.plusSeconds(100);
            return new Page(3, List.of(a, b), null);
        });
        when(client.fetchObservations(anyList(), any(), any(), eq(2), eq(2))).thenReturn(new Page(3, List.of(c), null));
        var stats = new IotLabStats();
        stats.addInserted(3);
        when(ingest.ingest(any(), any())).thenReturn(new IotLabIngestService.Result(stats, NOW.minusSeconds(10)));
        var run = poller.synchronize(null);
        verify(client).fetchObservations(List.of(104L), NOW.minus(Duration.ofDays(3)), NOW, 2, 2);
        assertThat(run.statistics().fetched()).isEqualTo(3);
        assertThat(run.statistics().inserted()).isEqualTo(3);
        assertThat(run.statistics().pages()).isEqualTo(2);
        assertThat(mapping.getLastResultTime()).isEqualTo(NOW.minusSeconds(10));
        assertThat(run.insertedPerStream()).containsEntry(104L, 3L);
    }

    @Test
    void maximumPagesPreservesOldestPendingRangeAndResumesAfterRestart() {
        p.setPageSize(1);
        p.setMaxPagesPerRun(1);
        when(client.fetchObservations(anyList(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new Page(3, List.of(row("TEST-a", "1 °C", NOW.minusSeconds(10))), null));
        var run = poller.synchronize(null);
        assertThat(run.outcome()).isEqualTo("INCOMPLETE");
        assertThat(mapping.getLastResultTime()).isNull();
        assertThat(mapping.getLastSuccessAt()).isNull();
        Instant from = NOW.minus(Duration.ofDays(3));
        Instant midpoint = from.plus(Duration.ofHours(36));
        assertThat(mapping.getPendingFrom()).isEqualTo(from);
        assertThat(mapping.getPendingEnd()).isEqualTo(midpoint);
        assertThat(mapping.getPendingTo()).isEqualTo(NOW);
        empty();
        var restarted = new IotLabPoller(p, client, ingest, mappings, gate, clock, progress, runLog, alertEvaluation);
        restarted.synchronize(null);
        verify(client).fetchObservations(List.of(104L), from, midpoint, 1, 0);
        assertThat(mapping.getPendingFrom()).isEqualTo(midpoint);
        assertThat(mapping.getPendingEnd()).isEqualTo(NOW);
        restarted.synchronize(null);
        assertThat(mapping.getPendingFrom()).isNull();
        assertThat(mapping.getLastSuccessAt()).isEqualTo(NOW);
    }

    @Test
    void repeatedPagesCannotAdvanceCheckpointAndAreDeduplicated() {
        p.setPageSize(1);
        var a = row("TEST-repeat", "1 °C", NOW.minusSeconds(10));
        when(client.fetchObservations(anyList(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new Page(3, List.of(a), null));
        var run = poller.synchronize(null);
        assertThat(run.outcome()).isEqualTo("INCOMPLETE");
        assertThat(run.statistics().duplicates()).isEqualTo(1);
        assertThat(run.statistics().pages()).isEqualTo(2);
        verify(ingest).ingest(mapping, List.of(a));
        assertThat(mapping.getLastResultTime()).isNull();
    }

    @Test
    void unexpectedEmptyPageAndChangingCountAreIncomplete() {
        when(client.fetchObservations(anyList(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new Page(4, List.of(), null));
        assertThat(poller.synchronize(null).outcome()).isEqualTo("INCOMPLETE");
        assertThat(mapping.getLastResultTime()).isNull();
        mapping.setPendingFrom(null);
        p.setPageSize(1);
        when(client.fetchObservations(anyList(), any(), any(), anyInt(), eq(0)))
                .thenReturn(new Page(4, List.of(row("TEST-a", "1 °C", NOW.minusSeconds(10))), null));
        when(client.fetchObservations(anyList(), any(), any(), anyInt(), eq(1)))
                .thenReturn(new Page(5, List.of(row("TEST-b", "1 °C", NOW.minusSeconds(20))), null));
        assertThat(poller.synchronize(null).outcome()).isEqualTo("INCOMPLETE");
    }

    @Test
    void pageNetworkFailureRetainsWindowAndMeasurementCheckpoint() {
        p.setPageSize(1);
        mapping.setLastResultTime(NOW.minusSeconds(600));
        when(client.fetchObservations(anyList(), any(), any(), anyInt(), eq(0)))
                .thenReturn(new Page(2, List.of(row("TEST-a", "1 °C", NOW.minusSeconds(10))), null));
        when(client.fetchObservations(anyList(), any(), any(), anyInt(), eq(1)))
                .thenThrow(new IotLabException("REQUEST_TIMEOUT"));
        var stats = new IotLabStats();
        stats.addInserted(1);
        when(ingest.ingest(any(), any())).thenReturn(new IotLabIngestService.Result(stats, NOW.minusSeconds(10)));
        assertThat(poller.synchronize(null).outcome()).isEqualTo("PARTIAL");
        assertThat(mapping.getLastResultTime()).isEqualTo(NOW.minusSeconds(600));
        assertThat(mapping.getPendingEnd()).isEqualTo(NOW);
        assertThat(mapping.getLastError()).isEqualTo("REQUEST_TIMEOUT");
    }

    @Test
    void persistenceFailureDoesNotAdvanceCheckpointOrStopOtherMapping() {
        empty();
        var other = mapping(105);
        when(mappings.findByEnabledTrueOrderByStreamIdAsc()).thenReturn(List.of(mapping, other));
        var stats = new IotLabStats();
        stats.addErrors(1);
        when(ingest.ingest(eq(mapping), any())).thenReturn(new IotLabIngestService.Result(stats, NOW));
        var run = poller.synchronize(null);
        assertThat(run.outcome()).isEqualTo("FAILED");
        assertThat(mapping.getLastResultTime()).isNull();
        assertThat(mapping.getLastSuccessAt()).isNull();
        assertThat(other.getLastSuccessAt()).isEqualTo(NOW);
        verify(client).fetchObservations(List.of(104L), NOW.minus(Duration.ofDays(3)), NOW, 90, 0);
        verify(client).fetchObservations(List.of(105L), NOW.minus(Duration.ofDays(3)), NOW, 90, 0);
    }

    @Test
    void differentMappingCheckpointsUseTheirOwnSafeWindows() {
        empty();
        var other = mapping(105);
        other.setLastResultTime(NOW.minus(Duration.ofHours(12)));
        when(mappings.findByEnabledTrueOrderByStreamIdAsc()).thenReturn(List.of(mapping, other));
        poller.synchronize(null);
        verify(client).fetchObservations(List.of(104L), NOW.minus(Duration.ofDays(3)), NOW, 90, 0);
        verify(client).fetchObservations(List.of(105L), NOW.minus(Duration.ofHours(12)).minus(Duration.ofMinutes(40)),
                NOW, 90, 0);
    }

    @Test
    void oneWindowNetworkFailureDoesNotStopIndependentWindow() {
        var other = mapping(105);
        other.setLastResultTime(NOW.minusSeconds(600));
        when(mappings.findByEnabledTrueOrderByStreamIdAsc()).thenReturn(List.of(mapping, other));
        when(client.fetchObservations(eq(List.of(104L)), any(), any(), anyInt(), anyInt()))
                .thenThrow(new IotLabException("REQUEST_TIMEOUT"));
        when(client.fetchObservations(eq(List.of(105L)), any(), any(), anyInt(), anyInt()))
                .thenReturn(new Page(0, List.of(), null));
        poller.synchronize(null);
        assertThat(other.getLastSuccessAt()).isEqualTo(NOW);
        assertThat(mapping.getLastSuccessAt()).isNull();
    }

    @Test
    void manualAndScheduledSyncShareSingleFlight() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var pool = Executors.newSingleThreadExecutor();
        when(client.fetchObservations(anyList(), any(), any(), anyInt(), anyInt())).thenAnswer(i -> {
            entered.countDown();
            if (!release.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException();
            }
            return new Page(0, List.of(), null);
        });
        try {
            var active = pool.submit(poller::scheduledSync);
            assertThat(entered.await(3, TimeUnit.SECONDS)).isTrue();
            assertThat(poller.isRunning()).isTrue();
            assertThat(poller.synchronize(3).outcome()).isEqualTo("BUSY");
            poller.scheduledSync();
            verify(client, times(1)).fetchObservations(anyList(), any(), any(), anyInt(), anyInt());
            release.countDown();
            active.get(3, TimeUnit.SECONDS);
            assertThat(poller.isRunning()).isFalse();
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void invalidManualBoundsAreRejectedAndSecretsDoNotEscapeBoundary() {
        assertThatThrownBy(() -> poller.synchronize(31)).hasMessage("BACKFILL_DAYS_INVALID");
        when(mappings.findByEnabledTrueOrderByStreamIdAsc())
                .thenThrow(new IllegalStateException("TEST-secret-password"));
        assertThat(poller.synchronize(null).outcome()).isEqualTo("FAILED");
        assertThat(poller.lastRun().toString()).doesNotContain("TEST-secret-password");
    }

    @Test
    void outOfWindowResponseCannotAdvanceCheckpoint() {
        when(client.fetchObservations(anyList(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new Page(1, List.of(row("TEST-future", "1 °C", NOW.plusSeconds(10))), null));
        poller.synchronize(null);
        assertThat(mapping.getLastResultTime()).isNull();
        assertThat(mapping.getLastError()).isEqualTo("RESPONSE_OUTSIDE_WINDOW");
    }

    @Test
    void outsideWindowCheckUsesInclusiveNormalizedBounds() {
        clock.now = NOW.plusNanos(595291000);
        Instant rawFrom = clock.now.minusSeconds(60);
        mapping.setPendingFrom(rawFrom);
        mapping.setPendingEnd(clock.now);
        mapping.setPendingTo(clock.now);
        var window = new IotLabTimeWindow(rawFrom, clock.now);
        when(client.fetchObservations(anyList(), any(), any(), anyInt(), anyInt())).thenReturn(new Page(2,
                List.of(row("TEST-floor", "1 °C", window.from()), row("TEST-ceil", "1 °C", window.to())), null));
        assertThat(poller.synchronize(null).outcome()).isEqualTo("COMPLETED");
        verify(client).fetchObservations(List.of(104L), window.from(), window.to(), 90, 0);
        assertThat(mapping.getLastError()).isNull();
    }

    @Test
    void resetStartOverridesManualDaysOnceWithoutDiscardingExistingMeasurementCheckpoint() {
        empty();
        Instant from = NOW.minusSeconds(3600).plusNanos(123456);
        states.get(104L).setRestartFrom(from);
        mapping.setLastResultTime(NOW.minusSeconds(300));
        poller.synchronize(7);
        verify(client).fetchObservations(List.of(104L), IotLabTimeWindow.floor(from), NOW, 90, 0);
        assertThat(states.get(104L).getRestartFrom()).isNull();
        assertThat(mapping.getLastResultTime()).isEqualTo(NOW.minusSeconds(300));
        poller.synchronize(null);
        verify(client).fetchObservations(List.of(104L), NOW.minusSeconds(2700), NOW, 90, 0);
    }

    @Test
    void blockedAfterThreeIdenticalFailuresOnSameWindowSurvivesPollerRestart() {
        when(client.fetchObservations(anyList(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new Page(1, List.of(row("TEST-outside", "1 °C", NOW.plusSeconds(60))), null));
        for (int n = 0; n < 3; n++) {
            poller.synchronize(null);
        }
        var state = states.get(104L);
        assertThat(state.getConsecutiveFailures()).isEqualTo(3);
        assertThat(state.getBlockedSince()).isEqualTo(NOW);
        assertThat(state.detail().count()).isEqualTo(1);
        assertThat(state.detail().maxResultTime()).isEqualTo(NOW.plusSeconds(60));
        assertThat(mapping.getPendingFrom()).isNotNull();
        new IotLabPoller(p, client, ingest, mappings, gate, clock, progress, runLog, alertEvaluation).synchronize(null);
        verify(client, times(3)).fetchObservations(anyList(), any(), any(), anyInt(), anyInt());
    }

    @Test
    void changedFailureOrWindowRestartsConsecutiveCounterAndBudgetWaitDoesNotCount() {
        var s = states.get(104L);
        var window = new IotLabTimeWindow(NOW.minusSeconds(100), NOW);
        s.fail("REQUEST_TIMEOUT", window, null, null, null, NOW);
        s.fail("REQUEST_TIMEOUT", window, null, null, null, NOW);
        s.fail("RESPONSE_OUTSIDE_WINDOW", window, null, null, 1L, NOW);
        assertThat(s.getConsecutiveFailures()).isEqualTo(1);
        s.fail("RESPONSE_OUTSIDE_WINDOW", new IotLabTimeWindow(NOW.minusSeconds(200), NOW), null, null, 1L, NOW);
        assertThat(s.getConsecutiveFailures()).isEqualTo(1);
        assertThat(s.getBlockedSince()).isNull();
    }

    @Test
    void emptyWindowLogsOneWarnIncrementsEmptyRunsAndIsNotHealthy() {
        var logger = (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(IotLabPoller.class);
        var appender = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);
        try {
            states.get(104L).setObservedCadenceMillis(Duration.ofMinutes(17).toMillis());
            empty();
            assertThat(poller.synchronize(1).outcome()).isEqualTo("INCOMPLETE");
            assertThat(states.get(104L).getEmptyRuns()).isEqualTo(1);
            assertThat(mapping.getLastError()).isEqualTo("EMPTY_WINDOW");
            assertThat(mapping.getLastSuccessAt()).isNull();
            assertThat(mapping.getPendingFrom()).isNotNull();
            assertThat(appender.list.stream().filter(e -> e.getLevel() == ch.qos.logback.classic.Level.WARN
                    && e.getFormattedMessage().contains("empty window"))).hasSize(1);
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    void emptyWindowWithUnknownCadenceIsVisibleWithoutInventingCadenceOrBlockingBackfill() {
        states.get(104L).setObservedCadenceMillis(null);
        empty();
        assertThat(poller.synchronize(1).outcome()).isEqualTo("INCOMPLETE");
        assertThat(mapping.getLastSuccessAt()).isNull();
        assertThat(states.get(104L).getEmptyRuns()).isEqualTo(1);
        assertThat(mapping.getLastError()).isEqualTo("EMPTY_WINDOW_CADENCE_UNKNOWN");
        assertThat(mapping.getPendingFrom()).isNull();
    }

    @Test
    void perStreamSumsEqualTotalsIncludingUnknownStreamsAndRejectedResponses() {
        var other = mapping(105);
        when(mappings.findByEnabledTrueOrderByStreamIdAsc()).thenReturn(List.of(mapping, other));
        var a = row("TEST-a", "1 °C", NOW.minusSeconds(10));
        var b = new Observation("105", "TEST-b", "bad", NOW.minusSeconds(20).toString());
        var unknown = new Observation(null, "TEST-u", "1", NOW.minusSeconds(10).toString());
        when(client.fetchObservations(anyList(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new Page(3, List.of(a, b, unknown), null));
        var first = new IotLabStats();
        first.addInserted(1);
        var second = new IotLabStats();
        second.addSkippedNonNumeric(1);
        when(ingest.ingest(eq(mapping), any())).thenReturn(new IotLabIngestService.Result(first, NOW.minusSeconds(10)));
        when(ingest.ingest(eq(other), any())).thenReturn(new IotLabIngestService.Result(second, null));
        assertSums(poller.synchronize(1).statistics());
        when(client.fetchObservations(anyList(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new Page(1, List.of(row("TEST-out", "1", NOW.plusSeconds(10))), null));
        when(ingest.ingest(any(), any())).thenReturn(new IotLabIngestService.Result(new IotLabStats(), null));
        assertSums(poller.synchronize(1).statistics());
    }

    private static void assertSums(IotLabStats.Snapshot totals) {
        assertThat(totals.perStream().values().stream().mapToLong(IotLabStats.StreamSnapshot::fetched).sum())
                .isEqualTo(totals.fetched());
        assertThat(totals.perStream().values().stream().mapToLong(IotLabStats.StreamSnapshot::inserted).sum())
                .isEqualTo(totals.inserted());
        assertThat(totals.perStream().values().stream().mapToLong(IotLabStats.StreamSnapshot::duplicates).sum())
                .isEqualTo(totals.duplicates());
        assertThat(totals.perStream().values().stream().mapToLong(IotLabStats.StreamSnapshot::skipped).sum())
                .isEqualTo(totals.skipped());
    }

    @Test
    void sameWindowStreamsAreFetchedIndividuallyToAvoidPlatformNullPadding() {
        var other = mapping(105);
        when(mappings.findByEnabledTrueOrderByStreamIdAsc()).thenReturn(List.of(mapping, other));
        when(client.fetchObservations(eq(List.of(104L)), any(), any(), anyInt(), anyInt()))
                .thenReturn(new Page(1, List.of(row("TEST-a", "1 °C", NOW.minusSeconds(10))), null));
        when(client.fetchObservations(eq(List.of(105L)), any(), any(), anyInt(), anyInt()))
                .thenReturn(
                        new Page(2,
                                List.of(new Observation("105", "TEST-b", "2 °C", NOW.minusSeconds(10).toString()),
                                        new Observation("105", "TEST-c", "3 °C", NOW.minusSeconds(20).toString())),
                                null));
        var run = poller.synchronize(1);
        assertThat(run.statistics().perStream().get("104").fetched()).isEqualTo(1);
        assertThat(run.statistics().perStream().get("105").fetched()).isEqualTo(2);
        assertThat(run.statistics().fetched()).isEqualTo(3);
        verify(client, never()).fetchObservations(argThat(ids -> ids.size() > 1), any(), any(), anyInt(), anyInt());
        assertSums(run.statistics());
    }

    @Test
    void pageBudgetRotatesGroupsAndNeverShrinksAnUnattemptedWindow() {
        p.setMaxPagesPerRun(1);
        empty();
        var other = mapping(105);
        other.setLastResultTime(NOW.minusSeconds(600));
        when(mappings.findByEnabledTrueOrderByStreamIdAsc()).thenReturn(List.of(mapping, other));
        poller.synchronize(null);
        assertThat(other.getLastError()).isEqualTo("PAGE_BUDGET_WAITING");
        assertThat(other.getPendingEnd()).isEqualTo(NOW);
        assertThat(other.getLastSuccessAt()).isNull();
        poller.synchronize(null);
        assertThat(other.getLastSuccessAt()).isEqualTo(NOW);
        verify(client).fetchObservations(List.of(105L), NOW.minusSeconds(3000), NOW, 90, 0);
    }
}
