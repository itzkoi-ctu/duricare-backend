package ctu.project.duricare.weather;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.weather.exception.WeatherFailure;
import ctu.project.duricare.weather.repository.WeatherAcquisitionRepository;
import ctu.project.duricare.weather.repository.WeatherDatabase;
import ctu.project.duricare.weather.repository.WeatherJobRepository;
import ctu.project.duricare.weather.service.WeatherPlanner;

import static ctu.project.duricare.weather.dto.WeatherTypes.Dataset;
import static ctu.project.duricare.weather.dto.WeatherTypes.Kind;
import static ctu.project.duricare.weather.dto.WeatherTypes.Variable;
import static ctu.project.duricare.weather.dto.WeatherTypes.Window;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@IsolatedDatabaseTest
class WeatherLimitsIntegrationTest {
    @Test
    void independentReplicaClaimsCannotBothOwnOneJob() throws Exception {
        try (var f = new WeatherTestDatabase()) {
            var a = new WeatherJobRepository(f.db, new WeatherAcquisitionRepository(f.db));
            var otherDb = new WeatherDatabase(f.runtime, f.schema);
            var b = new WeatherJobRepository(otherDb, new WeatherAcquisitionRepository(otherDb));
            var loc = a.enroll(f.farm(), 1, true);
            a.enqueue(loc, Dataset.OPEN_METEO_ERA5_V1, "BACKFILL",
                    new Window(Instant.parse("2026-11-01T00:00:00Z"), Instant.parse("2026-11-02T00:00:00Z")),
                    "TEST:two-replicas", 1L);
            var pool = Executors.newFixedThreadPool(2);
            var start = new CountDownLatch(1);
            try {
                var one = pool.submit(() -> {
                    start.await();
                    return a.claim(false, true);
                });
                var two = pool.submit(() -> {
                    start.await();
                    return b.claim(false, true);
                });
                start.countDown();
                var x = one.get(6, TimeUnit.SECONDS);
                var y = two.get(6, TimeUnit.SECONDS);
                assertTrue((x == null) ^ (y == null));
                assertEquals(1,
                        f.db.jdbc.queryForObject("SELECT count(*) FROM " + f.schema + ".wx_attempt", Integer.class));
            } finally {
                pool.shutdownNow();
            }
        }
    }
    @Test
    void sixConcurrentEnrollmentRequestsAdmitOnlyFive() throws Exception {
        try (var f = new WeatherTestDatabase()) {
            var jobs = new WeatherJobRepository(f.db, new WeatherAcquisitionRepository(f.db));
            var farms = new ArrayList<Long>();
            for (int i = 0; i < 6; i++) {
                farms.add(f.farm());
            }
            var pool = Executors.newFixedThreadPool(6);
            var start = new CountDownLatch(1);
            var results = new ArrayList<Future<Boolean>>();
            try {
                for (long farm : farms) {
                    results.add(pool.submit(() -> {
                        start.await();
                        try {
                            jobs.enroll(farm, 1, true);
                            return true;
                        } catch (WeatherFailure full) {
                            assertEquals(429, full.status());
                            return false;
                        }
                    }));
                }
                start.countDown();
                int admitted = 0;
                for (var r : results) {
                    if (r.get(10, TimeUnit.SECONDS)) {
                        admitted++;
                    }
                }
                assertEquals(5, admitted);
                assertEquals(5, jobs.enrolled().size());
            } finally {
                pool.shutdownNow();
            }
        }
    }
    @Test
    void twoHundredPriorDayReservationsBlockClaimWithoutRefundOrNewHttp() throws Exception {
        try (var f = new WeatherTestDatabase()) {
            var jobs = new WeatherJobRepository(f.db, new WeatherAcquisitionRepository(f.db));
            var loc = jobs.enroll(f.farm(), 1, true);
            var end = WeatherPlanner.day(f.db.now()).minusSeconds(6 * 86400);
            var range = new Window(end.minusSeconds(90 * 86400), end);
            for (int i = 0; i < 7; i++) {
                jobs.enqueue(loc, Dataset.OPEN_METEO_ERA5_V1, "BACKFILL", range, "TEST:budget:" + i, 1L);
            }
            // Explicit synthetic fixture seed, not a production clock/budget reset.
            f.admin("INSERT INTO @.wx_attempt(id,job_id,chunk_index,attempt_no,fence_epoch,reserved_at,outcome) SELECT gen_random_uuid(),j.id,g.chunk,g.attempt,1,date_trunc('day',clock_timestamp() AT TIME ZONE 'UTC') AT TIME ZONE 'UTC','FAILED' FROM @.wx_job j CROSS JOIN (SELECT c chunk,a attempt FROM generate_series(0,12) c CROSS JOIN generate_series(1,3) a) g LIMIT 200");
            assertNull(jobs.claim(false, true));
            assertEquals(200,
                    f.db.jdbc.queryForObject("SELECT count(*) FROM " + f.schema + ".wx_attempt", Integer.class));
        }
    }
    @Test
    void forecastPaginationPinsCaptureIdsAndHydratesOnlyThoseCaptures() throws Exception {
        var h = new WeatherQueryIntegrationTest();
        h.setup();
        var now = h.f.db.now();
        var w = new Window(WeatherPlanner.day(now), WeatherPlanner.day(now).plusSeconds(72 * 3600));
        h.persist(h.batch(Kind.FORECAST, w, BigDecimal.ONE, now.minusSeconds(20)));
        h.persist(h.batch(Kind.FORECAST, w, new BigDecimal("2"), now.minusSeconds(10)));
        try (var scope = h.owner()) {
            var first = h.service.forecasts(h.location.farmId(), w.from(), w.to(), null, null, null, null, 1, true,
                    null);
            assertEquals(1, first.items().size());
            assertNotNull(first.page().nextCursor());
            assertEquals(288, first.items().get(0).values().size());
            UUID a = first.items().get(0).captureId();
            assertTrue(first.items().get(0).values().stream()
                    .allMatch(v -> v.captureId().equals(a) && v.kind() == Kind.FORECAST));
            h.persist(h.batch(Kind.FORECAST, w, new BigDecimal("3"), h.f.db.now().minusMillis(1)));
            var second = h.service.forecasts(h.location.farmId(), w.from(), w.to(), null, null, null, null, 1, true,
                    first.page().nextCursor());
            assertEquals(1, second.items().size());
            assertNull(second.page().nextCursor());
            assertNotEquals(a, second.items().get(0).captureId());
            assertTrue(second.items().get(0).values().stream().filter(v -> v.variable() == Variable.precipitation)
                    .allMatch(v -> v.value().compareTo(BigDecimal.ONE) == 0));
        }
    }
    @Test
    void captureMembershipRejectsMissingIdentityAndDuplicateLogicalSlot() throws Exception {
        var h = new WeatherQueryIntegrationTest();
        h.setup();
        var w = h.past(1);
        h.persist(h.batch(Kind.HISTORICAL_FORECAST, w, BigDecimal.ONE, h.f.db.now().minusSeconds(10)));
        h.persist(h.batch(Kind.HISTORICAL_FORECAST, w, new BigDecimal("2"), h.f.db.now().minusSeconds(1)));
        String table = h.f.schema + ".wx_capture_value";
        String values = h.f.schema + ".wx_value_revision";
        assertThrows(DataIntegrityViolationException.class, () -> h.f.db.jdbc.update("INSERT INTO " + table
                + " SELECT capture_id,gen_random_uuid(),location_id,kind,dataset_key,variable,interval_start+interval '1 day',interval_end+interval '1 day' FROM "
                + table + " LIMIT 1"));
        assertThrows(DataIntegrityViolationException.class, () -> h.f.db.jdbc.update("INSERT INTO " + table
                + " SELECT a.capture_id,b.id,a.location_id,a.kind,a.dataset_key,a.variable,a.interval_start,a.interval_end FROM "
                + table + " a JOIN " + values
                + " b ON b.location_id=a.location_id AND b.kind=a.kind AND b.variable=a.variable AND b.interval_start=a.interval_start AND b.interval_end=a.interval_end AND b.id<>a.value_id LIMIT 1"));
    }
}
