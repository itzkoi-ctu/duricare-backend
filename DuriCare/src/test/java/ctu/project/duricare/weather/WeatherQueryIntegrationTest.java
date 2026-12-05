package ctu.project.duricare.weather;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.farm.service.FarmZoneScopeLookupAdapter;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.weather.config.WeatherSettings;
import ctu.project.duricare.weather.exception.WeatherFailure;
import ctu.project.duricare.weather.repository.WeatherAcquisitionRepository;
import ctu.project.duricare.weather.repository.WeatherAcquisitionTestAccess;
import ctu.project.duricare.weather.repository.WeatherDatabase;
import ctu.project.duricare.weather.repository.WeatherJobRepository;
import ctu.project.duricare.weather.repository.WeatherQueryRepository;
import ctu.project.duricare.weather.repository.WeatherQuerySnapshots;
import ctu.project.duricare.weather.service.WeatherCursor;
import ctu.project.duricare.weather.service.WeatherHistoryService;
import ctu.project.duricare.weather.service.WeatherJson;

import static ctu.project.duricare.weather.dto.WeatherRequests.BackfillRequest;
import static ctu.project.duricare.weather.dto.WeatherRequests.EnrollmentRequest;
import static ctu.project.duricare.weather.dto.WeatherRequests.EvidenceRequest;
import static ctu.project.duricare.weather.dto.WeatherRequests.SummaryRequest;
import static ctu.project.duricare.weather.dto.WeatherTypes.Batch;
import static ctu.project.duricare.weather.dto.WeatherTypes.Dataset;
import static ctu.project.duricare.weather.dto.WeatherTypes.Kind;
import static ctu.project.duricare.weather.dto.WeatherTypes.Location;
import static ctu.project.duricare.weather.dto.WeatherTypes.Point;
import static ctu.project.duricare.weather.dto.WeatherTypes.Variable;
import static ctu.project.duricare.weather.dto.WeatherTypes.Window;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

@IsolatedDatabaseTest
class WeatherQueryIntegrationTest {
    WeatherTestDatabase f;
    WeatherAcquisitionRepository acquisitions;
    WeatherJobRepository jobs;
    WeatherHistoryService service;
    CurrentUserContext users;
    Location location;
    WeatherCursor cursor;
    @BeforeEach
    void setup() throws Exception {
        f = new WeatherTestDatabase();
        f.admin("SET ROLE test_wx_owner;CREATE TABLE @.app_user(id bigint PRIMARY KEY,email text UNIQUE,role text,farm_id bigint,enabled boolean);GRANT SELECT,UPDATE(enabled) ON @.app_user TO test_wx_runtime;RESET ROLE;");
        acquisitions = new WeatherAcquisitionRepository(f.db);
        jobs = new WeatherJobRepository(f.db, acquisitions);
        long farm = f.farm();
        location = jobs.enroll(farm, 1, true);
        f.admin("INSERT INTO @.app_user VALUES(101,'owner@weather.invalid','OWNER'," + farm
                + ",true),(102,'admin@weather.invalid','ADMIN',NULL,true),(103,'expert@weather.invalid','EXPERT',NULL,true)");
        users = new CurrentUserContext(new FarmZoneScopeLookupAdapter(mock(ZoneRepository.class)));
        var secret = Base64.getEncoder()
                .encodeToString("TEST-ONLY-WEATHER-CURSOR-SIGNING-KEY-0001".getBytes(StandardCharsets.UTF_8));
        cursor = new WeatherCursor(new JwtService(secret, 15, 30, false, new MockEnvironment()));
        var queries = new WeatherQueryRepository(f.db);
        var snapshots = new WeatherQuerySnapshots(f.db, queries, cursor);
        service = new WeatherHistoryService(new WeatherSettings(true, true, true, true), users, f.db, acquisitions,
                queries, snapshots, cursor, jobs);
    }
    CurrentUserContext.Scope owner() {
        return users.withIdentity(
                new CurrentUserContext.Identity("owner@weather.invalid", Role.OWNER, location.farmId(), false));
    }
    CurrentUserContext.Scope admin() {
        return users.withIdentity(new CurrentUserContext.Identity("admin@weather.invalid", Role.ADMIN, null, false));
    }
    Batch batch(Kind kind, Window w, BigDecimal amount, Instant fetched) {
        var points = new ArrayList<Point>();
        long hours = Duration.between(w.from(), w.to()).toHours();
        for (int i = 0; i < hours; i++) {
            Instant t = w.from().plusSeconds(i * 3600L);
            points.add(new Point(Variable.precipitation, t, t.plusSeconds(3600), amount));
            points.add(new Point(Variable.temperature_2m, t, t, new BigDecimal("29")));
            points.add(new Point(Variable.relative_humidity_2m, t, t, new BigDecimal("70")));
            points.add(new Point(Variable.weather_code, t, t, new BigDecimal("3")));
        }
        return new Batch(kind, Dataset.OPEN_METEO_FORECAST_V1, w, fetched.minusSeconds(1), fetched, null, null, 10.0,
                105.0, 4.0, "UTC", 0, WeatherJson.hash("TEST:" + kind + ":" + amount + ":" + fetched),
                WeatherJson.hash("TEST request"), points, amount != null);
    }
    WeatherJobRepository.Lease lease(Location l, Window w, Kind kind) {
        jobs.enqueue(l, Dataset.OPEN_METEO_FORECAST_V1, "POLL", w, "TEST:" + UUID.randomUUID(), 101L);
        return jobs.claim(true, false);
    }
    void persist(Batch b) {
        var l = lease(location, b.window(), b.kind());
        jobs.complete(l, List.of(b), 100);
        if (!b.complete()) {
            long version = f.db.jdbc.queryForObject("SELECT version FROM " + f.schema + ".wx_job WHERE id=?",
                    Long.class, l.jobId());
            jobs.cancel(l.jobId(), version);
        }
    }
    Window past(int hours) {
        Instant end = f.db.now().truncatedTo(ChronoUnit.HOURS);
        return new Window(end.minusSeconds(hours * 3600L), end);
    }
    @Test
    void scopedHistorySummaryAndDecimalFullZeroAreDistinctFromUnavailable() {
        var w = past(24);
        persist(batch(Kind.HISTORICAL_FORECAST, w, BigDecimal.ZERO, f.db.now().minusSeconds(1)));
        try (var scope = owner()) {
            var s = service.summary(location.farmId(), "PAST", 24, Kind.HISTORICAL_FORECAST, w.to(), null, null);
            assertEquals("AVAILABLE", s.status());
            assertEquals(0, s.totalMm().compareTo(BigDecimal.ZERO));
            assertEquals(86400, s.coverage().coveredSeconds());
            assertNull(s.source().providerIssuedAt());
            assertEquals("MODEL_DERIVED_NOT_STATION_OBSERVATION", s.source().dataBasis());
            var page = service.history(location.farmId(), Kind.HISTORICAL_FORECAST, w.from(), w.to(), null,
                    Set.of(Variable.precipitation), 20, null, null);
            assertEquals(20, page.items().size());
            assertNotNull(page.page().nextCursor());
            assertThrows(ForbiddenException.class, () -> service.summary(location.farmId() + 1, "PAST", 24,
                    Kind.HISTORICAL_FORECAST, null, null, null));
        }
        try (var scope = users
                .withIdentity(new CurrentUserContext.Identity("expert@weather.invalid", Role.EXPERT, null, false))) {
            assertThrows(ForbiddenException.class,
                    () -> service.summary(location.farmId(), "PAST", 24, Kind.HISTORICAL_FORECAST, null, null, null));
        }
    }
    @Test
    void latestMissingHistoryDoesNotBorrowOldValueAndForecastIsSingleVintage() {
        var w = past(24);
        persist(batch(Kind.HISTORICAL_FORECAST, w, BigDecimal.ONE, f.db.now().minusSeconds(10)));
        persist(batch(Kind.HISTORICAL_FORECAST, w, null, f.db.now().minusSeconds(1)));
        var future = new Window(w.to().plusSeconds(3600), w.to().plusSeconds(49 * 3600));
        persist(batch(Kind.FORECAST, future, BigDecimal.ONE, f.db.now().minusSeconds(10)));
        persist(batch(Kind.FORECAST, future, null, f.db.now().minusSeconds(1)));
        try (var scope = owner()) {
            assertEquals("UNAVAILABLE", service
                    .summary(location.farmId(), "PAST", 24, Kind.HISTORICAL_FORECAST, w.to(), null, null).status());
            var s = service.summary(location.farmId(), "FUTURE", 48, null, future.from(), null, null);
            assertEquals("UNAVAILABLE", s.status());
            assertNull(s.totalMm());
        }
    }
    @Test
    void twoConnectionsLateCommitCannotChangePagesOrReceiptReplay() throws Exception {
        var w = past(2);
        persist(batch(Kind.HISTORICAL_FORECAST, w, BigDecimal.ONE, f.db.now().minusSeconds(10)));
        var lease = lease(location, w, Kind.HISTORICAL_FORECAST);
        var b = batch(Kind.HISTORICAL_FORECAST, w, new BigDecimal("2"), f.db.now().minusSeconds(1));
        // Synthetic writer isolates MVCC visibility from the ordinary writer's control lock.
        // It uses a second actual connection, keeps B's complete acquisition uncommitted.
        try (var connection = f.runtime.getConnection()) {
            connection.setAutoCommit(false);
            var second = new WeatherDatabase(new SingleConnectionDataSource(connection, true), f.schema);
            WeatherAcquisitionTestAccess.insert(new WeatherAcquisitionRepository(second), lease.jobId(), lease.chunk(),
                    lease.attemptId(), location, List.of(b));
            try (var scope = owner()) {
                var cutoff = f.db.now();
                var first = service.history(location.farmId(), Kind.HISTORICAL_FORECAST, w.from(), w.to(), null,
                        Set.of(Variable.precipitation), 1, cutoff, null);
                assertEquals(1, first.items().size());
                assertEquals(0, first.items().get(0).value().compareTo(BigDecimal.ONE));
                UUID key = UUID.randomUUID();
                var req = new EvidenceRequest(List.of(new SummaryRequest("PAST", 24, Kind.HISTORICAL_FORECAST, w.to())),
                        cutoff, null);
                var receipt = service.evidence(location.farmId(), key, req);
                connection.commit();
                var next = service.history(location.farmId(), Kind.HISTORICAL_FORECAST, w.from(), w.to(), null,
                        Set.of(Variable.precipitation), null, null, first.page().nextCursor());
                assertEquals(1, next.items().size());
                assertNotEquals(first.items().get(0).valueId(), next.items().get(0).valueId());
                assertEquals(0, next.items().get(0).value().compareTo(BigDecimal.ONE));
                assertNotEquals(first.items().get(0).intervalEnd(), next.items().get(0).intervalEnd());
                var repeat = service.history(location.farmId(), Kind.HISTORICAL_FORECAST, w.from(), w.to(), null,
                        Set.of(Variable.precipitation), null, null, first.page().nextCursor());
                assertEquals(next, repeat);
                assertEquals(receipt, service.evidence(location.farmId(), key, req));
                var fresh = service.history(location.farmId(), Kind.HISTORICAL_FORECAST, w.from(), w.to(), null,
                        Set.of(Variable.precipitation), 10, cutoff, null);
                assertTrue(fresh.items().stream().allMatch(v -> v.value().compareTo(new BigDecimal("2")) == 0));
            }
        }
    }
    @Test
    void revisionsAtoBtoARemainAsKnownAndDoNotReclassifyExpiredForecast() {
        var w = past(24);
        Instant a = f.db.now().minusSeconds(30), b = a.plusSeconds(10), c = a.plusSeconds(20);
        persist(batch(Kind.HISTORICAL_FORECAST, w, BigDecimal.ONE, a));
        persist(batch(Kind.HISTORICAL_FORECAST, w, new BigDecimal("2"), b));
        persist(batch(Kind.HISTORICAL_FORECAST, w, BigDecimal.ONE, c));
        try (var scope = owner()) {
            var early = service.summary(location.farmId(), "PAST", 24, Kind.HISTORICAL_FORECAST, w.to(),
                    a.plusSeconds(1), null);
            var changed = service.summary(location.farmId(), "PAST", 24, Kind.HISTORICAL_FORECAST, w.to(),
                    b.plusSeconds(1), null);
            var reverted = service.summary(location.farmId(), "PAST", 24, Kind.HISTORICAL_FORECAST, w.to(),
                    c.plusSeconds(1), null);
            assertEquals(0, early.totalMm().compareTo(new BigDecimal("24")));
            assertEquals(0, changed.totalMm().compareTo(new BigDecimal("48")));
            assertEquals(early.totalMm(), reverted.totalMm());
            assertNotEquals(early.captureIds(), reverted.captureIds());
            assertThrows(WeatherFailure.class, () -> service.history(location.farmId(), Kind.FORECAST, w.from(), w.to(),
                    null, null, null, null, null));
        }
    }
    @Test
    void cursorTamperChangedFilterLimitOtherActorAndExpiryDoNotReselect() throws Exception {
        var w = past(2);
        persist(batch(Kind.HISTORICAL_FORECAST, w, BigDecimal.ONE, f.db.now().minusSeconds(1)));
        try (var scope = owner()) {
            var p = service.history(location.farmId(), Kind.HISTORICAL_FORECAST, w.from(), w.to(), null,
                    Set.of(Variable.precipitation), 1, null, null);
            String token = p.page().nextCursor();
            assertThrows(WeatherFailure.class, () -> service.history(location.farmId(), Kind.HISTORICAL_FORECAST,
                    w.from(), w.to(), null, Set.of(Variable.precipitation), 2, null, token));
            assertThrows(WeatherFailure.class, () -> service.history(location.farmId(), Kind.HISTORICAL_FORECAST,
                    w.from(), w.to().minusSeconds(3600), null, Set.of(Variable.precipitation), 1, null, token));
            assertThrows(WeatherFailure.class,
                    () -> service.history(location.farmId(), Kind.HISTORICAL_FORECAST, w.from(), w.to(), null,
                            Set.of(Variable.precipitation), 1, null, token.substring(0, token.length() - 4) + "AAAA"));
            try (var admin = admin()) {
                assertThrows(WeatherFailure.class, () -> service.history(location.farmId(), Kind.HISTORICAL_FORECAST,
                        w.from(), w.to(), null, Set.of(Variable.precipitation), 1, null, token));
            }
            f.admin("UPDATE @.wx_query_snapshot SET created_at=created_at-interval '2 days',expires_at=expires_at-interval '2 days' WHERE id='"
                    + p.page().querySnapshotId() + "'");
            assertEquals("query_snapshot_expired",
                    assertThrows(WeatherFailure.class,
                            () -> service.history(location.farmId(), Kind.HISTORICAL_FORECAST, w.from(), w.to(), null,
                                    Set.of(Variable.precipitation), 1, null, token))
                            .code());
        }
    }
    @Test
    void expiredTransientSnapshotsCanBeCleanedButEvidenceSurvives() throws Exception {
        var w = past(2);
        persist(batch(Kind.HISTORICAL_FORECAST, w, BigDecimal.ONE, f.db.now().minusSeconds(1)));
        try (var scope = owner()) {
            var p = service.history(location.farmId(), Kind.HISTORICAL_FORECAST, w.from(), w.to(), null, null, 1, null,
                    null);
            var receipt = service.evidence(location.farmId(), UUID.randomUUID(), new EvidenceRequest(
                    List.of(new SummaryRequest("PAST", 24, Kind.HISTORICAL_FORECAST, w.to())), null, null));
            assertEquals(0,
                    f.db.jdbc.queryForObject("SELECT " + f.schema + ".wx_expire_query_snapshots()", Integer.class));
            f.admin("UPDATE @.wx_query_snapshot SET created_at=created_at-interval '2 days',expires_at=expires_at-interval '2 days'");
            assertEquals(1,
                    f.db.jdbc.queryForObject("SELECT " + f.schema + ".wx_expire_query_snapshots()", Integer.class));
            assertEquals(receipt, service.receipt(location.farmId(), receipt.receiptId()));
            assertEquals(0,
                    f.db.jdbc.queryForObject("SELECT count(*) FROM " + f.schema + ".wx_query_snapshot WHERE id=?",
                            Integer.class, p.page().querySnapshotId()));
        }
    }
    @Test
    void actorSnapshotQuotaAndReceiptIdempotencyConflictAreBounded() {
        var w = past(2);
        try (var scope = owner()) {
            for (int i = 0; i < 5; i++) {
                service.history(location.farmId(), Kind.HISTORICAL_FORECAST, w.from(), w.to(), null, null, 1, null,
                        null);
            }
            assertEquals(429, assertThrows(WeatherFailure.class, () -> service.history(location.farmId(),
                    Kind.HISTORICAL_FORECAST, w.from(), w.to(), null, null, 1, null, null)).status());
            var key = UUID.randomUUID();
            var req = new EvidenceRequest(List.of(new SummaryRequest("PAST", 24, Kind.HISTORICAL_FORECAST, w.to())),
                    null, null);
            service.evidence(location.farmId(), key, req);
            assertEquals(409, assertThrows(WeatherFailure.class,
                    () -> service.evidence(location.farmId(), key, new EvidenceRequest(
                            List.of(new SummaryRequest("PAST", 72, Kind.HISTORICAL_FORECAST, w.to())), null, null)))
                    .status());
        }
    }
    @Test
    void currentLocationQueriesDoNotBlendOldRevisionsAndOldCursorRemainsPinned() {
        var w = past(2);
        persist(batch(Kind.HISTORICAL_FORECAST, w, BigDecimal.ONE, f.db.now().minusSeconds(1)));
        try (var scope = owner()) {
            var p = service.history(location.farmId(), Kind.HISTORICAL_FORECAST, w.from(), w.to(), null,
                    Set.of(Variable.precipitation), 1, null, null);
            f.db.jdbc.update("UPDATE " + f.schema + ".farm SET latitude=11 WHERE id=?", location.farmId());
            var current = service.summary(location.farmId(), "PAST", 24, Kind.HISTORICAL_FORECAST, w.to(), null, null);
            assertEquals(2, current.locationRevision());
            assertEquals("UNAVAILABLE", current.status());
            var old = service.summary(location.farmId(), "PAST", 24, Kind.HISTORICAL_FORECAST, w.to(), null, 1L);
            assertFalse(old.currentLocation());
            assertEquals("PARTIAL", old.status());
            var next = service.history(location.farmId(), Kind.HISTORICAL_FORECAST, w.from(), w.to(), null,
                    Set.of(Variable.precipitation), 1, null, p.page().nextCursor());
            assertEquals(1, next.items().get(0).locationRevision());
            assertFalse(next.page().currentLocation());
        }
    }
    @Test
    void adminCommandsAndDisabledAccountCannotBypassServiceScope() throws Exception {
        try (var scope = owner()) {
            assertThrows(ForbiddenException.class, () -> service.job(UUID.randomUUID()));
            assertThrows(ForbiddenException.class,
                    () -> service.enroll(location.farmId(), new EnrollmentRequest(false, 1)));
        }
        try (var scope = admin()) {
            var response = service.backfill(location.farmId(), UUID.randomUUID(), new BackfillRequest(Kind.REANALYSIS,
                    Instant.parse("2026-11-01T00:00:00Z"), Instant.parse("2026-11-02T00:00:00Z"), 1));
            assertNotNull(response.job().get("jobId"));
            assertEquals(1,
                    service.jobs(null, null, null, null, null, null).get("items") instanceof List<?> l ? l.size() : 0);
        }
        f.admin("UPDATE @.app_user SET enabled=false WHERE id=101");
        try (var scope = owner()) {
            assertThrows(AuthenticationCredentialsNotFoundException.class,
                    () -> service.summary(location.farmId(), "PAST", 24, Kind.HISTORICAL_FORECAST, null, null, null));
        }
    }
}
