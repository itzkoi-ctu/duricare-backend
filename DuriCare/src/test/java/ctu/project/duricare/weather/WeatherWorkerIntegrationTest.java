package ctu.project.duricare.weather;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.weather.client.WeatherAdapter;
import ctu.project.duricare.weather.client.WeatherHttpClient;
import ctu.project.duricare.weather.config.WeatherSettings;
import ctu.project.duricare.weather.exception.WeatherFailure;
import ctu.project.duricare.weather.repository.WeatherAcquisitionRepository;
import ctu.project.duricare.weather.repository.WeatherJobRepository;
import ctu.project.duricare.weather.worker.WeatherWorker;

import static ctu.project.duricare.weather.dto.WeatherTypes.Batch;
import static ctu.project.duricare.weather.dto.WeatherTypes.Dataset;
import static ctu.project.duricare.weather.dto.WeatherTypes.Location;
import static ctu.project.duricare.weather.dto.WeatherTypes.Window;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@IsolatedDatabaseTest
class WeatherWorkerIntegrationTest {
    WeatherTestDatabase f;
    WeatherAcquisitionRepository acquisitions;
    WeatherJobRepository jobs;
    @BeforeEach
    void setup() throws Exception {
        f = new WeatherTestDatabase();
        acquisitions = new WeatherAcquisitionRepository(f.db);
        jobs = new WeatherJobRepository(f.db, acquisitions);
    }
    Location enrolled() {
        long farm = f.farm();
        return jobs.enroll(farm, 1, true);
    }
    Window day() {
        return new Window(Instant.parse("2026-11-01T00:00:00Z"), Instant.parse("2026-11-02T00:00:00Z"));
    }
    UUID enqueue(Location loc) {
        return jobs.enqueue(loc, Dataset.OPEN_METEO_ERA5_V1, "BACKFILL", day(), "TEST:" + UUID.randomUUID(), 1L);
    }
    List<Batch> batch(WeatherJobRepository.Lease lease, String name) throws Exception {
        var now = Instant.now();
        return new WeatherAdapter().parse(Files.readAllBytes(Path.of("docs/weather-001/c0-v2/fixtures/" + name)),
                Dataset.OPEN_METEO_ERA5_V1, lease.location(), lease.window(), now, now.plusMillis(1));
    }
    @Test
    void acceptedBatchPersistsOnceAndCheckpointIsAtomicUnderReplay() throws Exception {
        var loc = enrolled();
        var id = enqueue(loc);
        var lease = jobs.claim(false, true);
        var b = batch(lease, "era5-one-day.json");
        var first = jobs.complete(lease, b, 100);
        assertEquals(first, jobs.complete(lease, b, 100));
        assertEquals(1, f.db.jdbc.queryForObject("SELECT count(*) FROM " + f.schema + ".wx_capture", Integer.class));
        assertEquals(96,
                f.db.jdbc.queryForObject("SELECT count(*) FROM " + f.schema + ".wx_capture_value", Integer.class));
        assertEquals(1, f.db.jdbc.queryForObject("SELECT next_chunk FROM " + f.schema + ".wx_job WHERE id=?",
                Integer.class, id));
        assertEquals("SUCCEEDED",
                f.db.jdbc.queryForObject("SELECT state FROM " + f.schema + ".wx_job WHERE id=?", String.class, id));
        assertEquals(0, f.db.jdbc.queryForObject(
                "SELECT count(*) FROM " + f.schema + ".wx_worker_slot WHERE lease_owner IS NOT NULL", Integer.class));
    }
    @Test
    void concurrentIdenticalEventWritersConvergeWithoutDuplicateCapture() throws Exception {
        enqueue(enrolled());
        var lease = jobs.claim(false, true);
        var batch = batch(lease, "era5-one-day.json");
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var a = pool.submit(() -> {
                start.await();
                return jobs.complete(lease, batch, 100);
            });
            var b = pool.submit(() -> {
                start.await();
                return jobs.complete(lease, batch, 100);
            });
            start.countDown();
            assertEquals(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS));
            assertEquals(1,
                    f.db.jdbc.queryForObject("SELECT count(*) FROM " + f.schema + ".wx_capture", Integer.class));
        } finally {
            pool.shutdownNow();
        }
    }
    @Test
    void changedPayloadCannotReuseAcceptedAttemptOrRewriteCheckpoint() throws Exception {
        enqueue(enrolled());
        var lease = jobs.claim(false, true);
        var original = batch(lease, "era5-one-day.json");
        jobs.complete(lease, original, 100);
        var b = original.get(0);
        var changed = new Batch(b.kind(), b.dataset(), b.window(), b.requestStartedAt(), b.fetchedAt(),
                b.requestStartDate(), b.requestEndDateInclusive(), b.gridLatitude(), b.gridLongitude(), b.elevation(),
                b.returnedTimezone(), b.offset(), "f".repeat(64), b.requestHash(), b.points(), b.complete());
        var error = assertThrows(WeatherFailure.class, () -> jobs.complete(lease, List.of(changed), 100));
        assertEquals(409, error.status());
        assertEquals("idempotency_conflict", error.code());
        assertEquals(1, f.db.jdbc.queryForObject("SELECT count(*) FROM " + f.schema + ".wx_capture", Integer.class));
        assertEquals(1, f.db.jdbc.queryForObject("SELECT next_chunk FROM " + f.schema + ".wx_job", Integer.class));
    }
    @Test
    void missingBoundaryPersistsPartialWithoutCheckpointAndStopsAfterThreeAttempts() throws Exception {
        var loc = enrolled();
        var range = new Window(day().from(), day().from().plusSeconds(7 * 86400));
        var id = jobs.enqueue(loc, Dataset.OPEN_METEO_ERA5_V1, "BACKFILL", range, "TEST:" + UUID.randomUUID(), 1L);
        for (int i = 1; i <= 3; i++) {
            var lease = jobs.claim(false, true);
            assertEquals(i, lease.attemptNo());
            jobs.complete(lease, batch(lease, "era5-boundary-null.json"), 100);
            f.admin("UPDATE @.wx_job SET next_attempt_at=clock_timestamp(),version=version+1 WHERE id='" + id + "'");
        }
        assertEquals("FAILED",
                f.db.jdbc.queryForObject("SELECT state FROM " + f.schema + ".wx_job WHERE id=?", String.class, id));
        assertEquals(0, f.db.jdbc.queryForObject("SELECT next_chunk FROM " + f.schema + ".wx_job WHERE id=?",
                Integer.class, id));
        assertEquals(3, f.db.jdbc.queryForObject("SELECT count(*) FROM " + f.schema + ".wx_capture", Integer.class));
        assertNull(jobs.claim(false, true));
    }
    @Test
    void staleLeaseAndAtoBtoAEditPreventAllCaptureAndCheckpointWrites() throws Exception {
        var loc = enrolled();
        enqueue(loc);
        var lease = jobs.claim(false, true);
        var values = batch(lease, "era5-one-day.json");
        f.db.jdbc.update("UPDATE " + f.schema + ".farm SET latitude=11 WHERE id=?", loc.farmId());
        f.db.jdbc.update("UPDATE " + f.schema + ".farm SET latitude=10 WHERE id=?", loc.farmId());
        assertThrows(WeatherFailure.class, () -> jobs.complete(lease, values, 100));
        assertFalse(jobs.heartbeat(lease));
        assertEquals(0, f.db.jdbc.queryForObject("SELECT count(*) FROM " + f.schema + ".wx_capture", Integer.class));
        var next = f.db.tx(() -> acquisitions.currentLocation(loc.farmId(), true));
        assertEquals(3, next.revision());
        assertFalse(next.enrolled());
    }
    @Test
    void expiredLeaseIsFencedAndCannotRenew() throws Exception {
        enqueue(enrolled());
        var lease = jobs.claim(false, true);
        var values = batch(lease, "era5-one-day.json");
        f.admin("UPDATE @.wx_worker_slot SET lease_until=clock_timestamp()-interval '1 second' WHERE id="
                + lease.slotId());
        assertFalse(jobs.heartbeat(lease));
        assertThrows(WeatherFailure.class, () -> jobs.complete(lease, values, 100));
        assertEquals(0, f.db.jdbc.queryForObject("SELECT count(*) FROM " + f.schema + ".wx_capture", Integer.class));
    }
    @Test
    void fourClusterSlotsAndTenMinuteReservationsAreDurableBounds() throws Exception {
        var loc = enrolled();
        for (int i = 0; i < 10; i++) {
            enqueue(loc);
        }
        var leases = new ArrayList<WeatherJobRepository.Lease>();
        for (int i = 0; i < 4; i++) {
            var lease = jobs.claim(false, true);
            assertNotNull(lease);
            leases.add(lease);
        }
        assertNull(jobs.claim(false, true));
        for (var lease : leases) {
            jobs.failed(lease, "HTTP_TERMINAL", false, null);
        }
        for (int i = 0; i < 6; i++) {
            var lease = jobs.claim(false, true);
            assertNotNull(lease);
            jobs.failed(lease, "HTTP_TERMINAL", false, null);
        }
        assertNull(jobs.claim(false, true));
        assertEquals(10, f.db.jdbc.queryForObject("SELECT count(*) FROM " + f.schema + ".wx_attempt", Integer.class));
    }
    @Test
    void workerHttpIsOutsideTransactionAndNoImplicitRetryLoop() throws Exception {
        enqueue(enrolled());
        var calls = new AtomicInteger();
        var client = new WeatherHttpClient(Clock.systemUTC()) {
            @Override
            public Response fetch(Dataset d, Location l, Window w) {
                assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
                calls.incrementAndGet();
                throw new Failure("HTTP_RETRYABLE", true, 60);
            }
        };
        try (var worker = new WeatherWorker(new WeatherSettings(true, false, true, false), jobs, client,
                Clock.systemUTC())) {
            assertTrue(worker.processOne());
            assertFalse(worker.processOne());
            assertEquals(1, calls.get());
        }
        assertEquals(1, f.db.jdbc.queryForObject("SELECT count(*) FROM " + f.schema + ".wx_attempt", Integer.class));
        assertEquals("PARTIAL", f.db.jdbc.queryForObject("SELECT state FROM " + f.schema + ".wx_job", String.class));
    }
    @Test
    void enrollmentQueueAndSameKeyConflictAreEnforced() {
        var loc = enrolled();
        UUID id = jobs.enqueue(loc, Dataset.OPEN_METEO_ERA5_V1, "BACKFILL", day(), "TEST:same", 1L);
        assertEquals(id, jobs.enqueue(loc, Dataset.OPEN_METEO_ERA5_V1, "BACKFILL", day(), "TEST:same", 1L));
        assertThrows(WeatherFailure.class, () -> jobs.enqueue(loc, Dataset.OPEN_METEO_ERA5_V1, "BACKFILL",
                new Window(day().from(), day().to().plusSeconds(86400)), "TEST:same", 1L));
        for (int i = 1; i < 10; i++) {
            enqueue(loc);
        }
        assertThrows(WeatherFailure.class, () -> enqueue(loc));
        for (int i = 1; i < 5; i++) {
            enrolled();
        }
        assertThrows(WeatherFailure.class, this::enrolled);
    }
}
