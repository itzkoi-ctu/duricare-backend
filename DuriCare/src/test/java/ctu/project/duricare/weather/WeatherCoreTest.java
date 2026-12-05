package ctu.project.duricare.weather;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import ctu.project.duricare.weather.client.WeatherAdapter;
import ctu.project.duricare.weather.config.WeatherSettings;
import ctu.project.duricare.weather.exception.WeatherFailure;
import ctu.project.duricare.weather.service.WeatherAggregator;
import ctu.project.duricare.weather.service.WeatherPlanner;

import static ctu.project.duricare.weather.dto.WeatherTypes.Batch;
import static ctu.project.duricare.weather.dto.WeatherTypes.Dataset;
import static ctu.project.duricare.weather.dto.WeatherTypes.Kind;
import static ctu.project.duricare.weather.dto.WeatherTypes.Location;
import static ctu.project.duricare.weather.dto.WeatherTypes.StoredValue;
import static ctu.project.duricare.weather.dto.WeatherTypes.Variable;
import static ctu.project.duricare.weather.dto.WeatherTypes.Window;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WeatherCoreTest {
    final Location location = new Location(UUID.randomUUID(), 1, 1, 10, 105, true);
    final Instant now = Instant.parse("2026-11-22T12:00:00Z");
    byte[] fixture(String name) throws Exception {
        return Files.readAllBytes(Path.of("docs/weather-001/c0-v2/fixtures/" + name));
    }
    List<Batch> archive(String name, int days) throws Exception {
        return new WeatherAdapter()
                .parse(fixture(name), Dataset.OPEN_METEO_ERA5_V1, location,
                        new Window(Instant.parse("2026-11-01T00:00:00Z"),
                                Instant.parse("2026-11-01T00:00:00Z").plusSeconds(days * 86400L)),
                        now, now.plusSeconds(1));
    }
    @Test
    void archiveOneDayIncludesFinalPrecedingHourAndDiscardsExtraDate() throws Exception {
        var b = archive("era5-one-day.json", 1).get(0);
        assertTrue(b.complete());
        assertEquals(96, b.points().size());
        var rain = b.points().stream().filter(p -> p.variable() == Variable.precipitation).toList();
        assertEquals(24, rain.size());
        assertEquals(Instant.parse("2026-11-02T00:00:00Z"), rain.get(23).end());
        assertEquals(b.window().from(), rain.get(0).start());
        assertEquals(LocalDate.parse("2026-11-02"), b.requestEndDateInclusive());
        assertEquals(Kind.REANALYSIS, b.kind());
    }
    @Test
    void archiveSevenDaysOwn168RainAnd168InstantSlots() throws Exception {
        var b = archive("era5-synthetic.json", 7).get(0);
        assertTrue(b.complete());
        assertEquals(672, b.points().size());
        for (var v : Variable.values()) {
            assertEquals(168, b.points().stream().filter(p -> p.variable() == v).count());
        }
        assertTrue(b.points().stream().filter(p -> p.variable() != Variable.precipitation)
                .noneMatch(p -> p.start().equals(b.window().to())));
    }
    @Test
    void genuinelyMissingFinalBoundaryRemainsMissingForNullAndAbsentEpoch() throws Exception {
        for (String name : List.of("era5-boundary-null.json", "era5-boundary-absent.json")) {
            var b = archive(name, 7).get(0);
            assertFalse(b.complete());
            assertEquals(672, b.points().size());
            var missing = b.points().stream().filter(p -> p.value() == null).toList();
            assertEquals(1, missing.size());
            assertEquals(Variable.precipitation, missing.get(0).variable());
            assertEquals(b.window().to(), missing.get(0).end());
        }
    }
    @Test
    void missingUnusedReadAheadDoesNotMakeLogicalChunkPartial() throws Exception {
        assertTrue(archive("era5-unused-null.json", 7).get(0).complete());
    }
    @Test
    void adjacentChunksHaveNoDuplicateVariableTimeSupport() throws Exception {
        var a = archive("era5-synthetic.json", 7).get(0);
        var b = new WeatherAdapter()
                .parse(fixture("era5-adjacent.json"), Dataset.OPEN_METEO_ERA5_V1, location,
                        new Window(a.window().to(), a.window().to().plusSeconds(7 * 86400)), now, now.plusSeconds(1))
                .get(0);
        var keys = new HashSet<String>();
        for (var batch : List.of(a, b)) {
            for (var p : batch.points()) {
                assertTrue(keys.add(p.variable() + ":" + p.start() + ":" + p.end()));
            }
        }
        assertEquals(1344, keys.size());
    }
    @Test
    void ninetyDaysUseThirteenEnvelopesAnd2472RawHours() {
        var chunks = WeatherPlanner.backfill(Dataset.OPEN_METEO_ERA5_V1, Instant.parse("2026-08-01T00:00:00Z"),
                Instant.parse("2026-10-30T00:00:00Z"), now);
        assertEquals(13, chunks.size());
        assertEquals(2472, chunks.stream().mapToLong(c -> Duration.between(c.from(), c.to()).toHours() + 24).sum());
        for (var c : chunks) {
            var p = WeatherPlanner.parameters(Dataset.OPEN_METEO_ERA5_V1, location, c);
            assertEquals(c.to().atZone(ZoneOffset.UTC).toLocalDate().toString(), p.get("end_date"));
        }
        assertThrows(WeatherFailure.class, () -> WeatherPlanner.backfill(Dataset.OPEN_METEO_ERA5_V1,
                chunks.get(0).from().minusSeconds(86400), chunks.get(12).to(), now));
        assertThrows(WeatherFailure.class, () -> WeatherPlanner.backfill(Dataset.OPEN_METEO_FORECAST_V1,
                now.minusSeconds(4 * 86400), WeatherPlanner.day(now), now));
    }
    @Test
    void forecastKindsNeverRelabelAndIssuedTimeIsNotInvented() throws Exception {
        var at = Instant.parse("2026-11-14T12:00:00Z");
        var batches = new WeatherAdapter().parse(fixture("forecast-synthetic.json"), Dataset.OPEN_METEO_FORECAST_V1,
                location, new Window(Instant.parse("2026-11-11T00:00:00Z"), Instant.parse("2026-11-17T23:00:00Z")), at,
                at.plusSeconds(2));
        assertEquals(Set.of(Kind.CURRENT_MODEL, Kind.HISTORICAL_FORECAST, Kind.FORECAST),
                batches.stream().map(Batch::kind).collect(Collectors.toSet()));
        for (var b : batches) {
            assertEquals(at.plusSeconds(2), b.fetchedAt());
            assertTrue(b.complete());
            for (var p : b.points()) {
                if (b.kind() == Kind.FORECAST) {
                    assertFalse(p.start().isBefore(at));
                }
            }
        }
    }
    @Test
    void malformedUnitsTimestampsAmountsAndOversizeBodyAreRejected() throws Exception {
        var raw = new String(fixture("era5-one-day.json"), StandardCharsets.UTF_8);
        for (String bad : List.of(raw.replace("\"mm\"", "\"inch\""), raw.replace("1.0,", "-1.0,"),
                raw.replace("29.5,", "\"NaN\","), raw.replaceFirst("1793491200", "1793491201"))) {
            assertThrows(WeatherFailure.class,
                    () -> new WeatherAdapter().parse(bad.getBytes(StandardCharsets.UTF_8), Dataset.OPEN_METEO_ERA5_V1,
                            location,
                            new Window(Instant.parse("2026-11-01T00:00:00Z"), Instant.parse("2026-11-02T00:00:00Z")),
                            now, now));
        }
        assertThrows(WeatherFailure.class, () -> new WeatherAdapter().parse(new byte[WeatherAdapter.MAX_BYTES + 1],
                Dataset.OPEN_METEO_ERA5_V1, location, new Window(now.minusSeconds(86400), now), now, now));
    }
    @Test
    void coordinateIdentityHandlesNegativeZeroAndRejectsNonfinite() {
        assertEquals(WeatherPlanner.coordinateHash(1, 1, -0.0, 0.0), WeatherPlanner.coordinateHash(1, 1, 0.0, -0.0));
        assertNotEquals(WeatherPlanner.coordinateHash(1, 1, 10, 105), WeatherPlanner.coordinateHash(1, 3, 10, 105));
        for (Double lat : Arrays.asList(null, Double.NaN, Double.POSITIVE_INFINITY, 91.0)) {
            assertThrows(WeatherFailure.class, () -> WeatherPlanner.coordinates(lat, 105.0));
        }
    }
    List<StoredValue> rain(Kind kind, Window window, int hours, BigDecimal amount) {
        var list = new ArrayList<StoredValue>();
        var capture = UUID.randomUUID();
        for (int i = 0; i < hours; i++) {
            var a = window.from().plusSeconds(i * 3600L);
            list.add(new StoredValue(UUID.randomUUID(), capture, 1, 1, kind, Dataset.OPEN_METEO_FORECAST_V1,
                    Variable.precipitation, "mm", a, a.plusSeconds(3600), "PRECEDING_HOUR", amount,
                    amount == null ? "MISSING" : "PRESENT", now, null, "a".repeat(64)));
        }
        return list;
    }
    @Test
    void fullZeroIsAvailableButMissingIsUnavailable() {
        var w = new Window(now.minusSeconds(86400), now);
        var zero = WeatherAggregator.summarize(location, true, Kind.HISTORICAL_FORECAST, w, now, now,
                rain(Kind.HISTORICAL_FORECAST, w, 24, BigDecimal.ZERO));
        assertEquals("AVAILABLE", zero.status());
        assertEquals(BigDecimal.ZERO, zero.totalMm());
        assertEquals(86400, zero.coverage().coveredSeconds());
        var absent = WeatherAggregator.summarize(location, true, Kind.HISTORICAL_FORECAST, w, now, now,
                rain(Kind.HISTORICAL_FORECAST, w, 24, null));
        assertEquals("UNAVAILABLE", absent.status());
        assertNull(absent.totalMm());
        assertNull(absent.knownSumMm());
    }
    @Test
    void partialStaleAndUnalignedWindowsCannotClaimFullTotal() {
        var w = new Window(now.minusSeconds(86400), now);
        var values = rain(Kind.HISTORICAL_FORECAST, w, 23, new BigDecimal("0.1"));
        var partial = WeatherAggregator.summarize(location, true, Kind.HISTORICAL_FORECAST, w, now, now, values);
        assertEquals("PARTIAL", partial.status());
        assertNull(partial.totalMm());
        assertEquals(new BigDecimal("2.3"), partial.knownSumMm());
        var stale = WeatherAggregator.summarize(location, true, Kind.HISTORICAL_FORECAST, w, now,
                now.plusSeconds(21601), rain(Kind.HISTORICAL_FORECAST, w, 24, BigDecimal.ONE));
        assertEquals("STALE", stale.status());
        assertNull(stale.totalMm());
        var unaligned = new Window(w.from().plusSeconds(300), w.to().plusSeconds(300));
        assertEquals("PARTIAL", WeatherAggregator.summarize(location, true, Kind.HISTORICAL_FORECAST, unaligned, now,
                now, rain(Kind.HISTORICAL_FORECAST, w, 24, BigDecimal.ONE)).status());
    }
    @Test
    void windowsUseElapsedUtcHoursAcrossDstAndDefaultsAreExplicit() {
        var at = ZonedDateTime.of(2026, 11, 1, 1, 30, 0, 0, ZoneId.of("America/New_York")).toInstant();
        var past = WeatherPlanner.summary("PAST", 24, null, at);
        var future = WeatherPlanner.summary("FUTURE", 48, null, at);
        assertEquals(86400, Duration.between(past.from(), past.to()).getSeconds());
        assertEquals(172800, Duration.between(future.from(), future.to()).getSeconds());
        assertEquals(0, future.from().getEpochSecond() % 3600);
        assertTrue(future.from().isAfter(at));
    }
    @Test
    void defaultFlagsOffAndDependentFlagsNeedHistory() {
        assertFalse(new WeatherSettings(false, false, false, false).history());
        for (int i = 0; i < 3; i++) {
            int n = i;
            assertThrows(IllegalStateException.class, () -> new WeatherSettings(false, n == 0, n == 1, n == 2));
        }
    }
}
