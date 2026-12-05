package ctu.project.duricare.weather.service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

import ctu.project.duricare.weather.exception.WeatherFailure;

import static ctu.project.duricare.weather.dto.WeatherTypes.Coverage;
import static ctu.project.duricare.weather.dto.WeatherTypes.Dataset;
import static ctu.project.duricare.weather.dto.WeatherTypes.Freshness;
import static ctu.project.duricare.weather.dto.WeatherTypes.Kind;
import static ctu.project.duricare.weather.dto.WeatherTypes.Location;
import static ctu.project.duricare.weather.dto.WeatherTypes.MissingInterval;
import static ctu.project.duricare.weather.dto.WeatherTypes.Source;
import static ctu.project.duricare.weather.dto.WeatherTypes.StoredValue;
import static ctu.project.duricare.weather.dto.WeatherTypes.Summary;
import static ctu.project.duricare.weather.dto.WeatherTypes.Variable;
import static ctu.project.duricare.weather.dto.WeatherTypes.Window;

/** WX-SUM-1: exact decimal sums of fully-contained, non-overlapping completed hours. */
public final class WeatherAggregator {
    private WeatherAggregator() {
    }
    public static Summary summarize(Location location, boolean currentLocation, Kind kind, Window window,
            Instant requestedAsOf, Instant knownAt, List<StoredValue> selected) {
        Dataset dataset = kind == Kind.REANALYSIS ? Dataset.OPEN_METEO_ERA5_V1 : Dataset.OPEN_METEO_FORECAST_V1;
        long ageLimit = kind == Kind.REANALYSIS ? 7 * 86400 : kind == Kind.FORECAST ? 7200 : 21600;
        var candidates = new TreeMap<Instant, StoredValue>();
        UUID forecastCapture = null;
        for (var v : selected) {
            if (v.farmId() != location.farmId() || v.locationRevision() != location.revision() || v.kind() != kind
                    || v.datasetKey() != dataset || v.variable() != Variable.precipitation
                    || v.fetchedAt().isAfter(knownAt)) {
                throw WeatherFailure.unavailable();
            }
            if (kind == Kind.FORECAST) {
                if (forecastCapture != null && !forecastCapture.equals(v.captureId())) {
                    throw WeatherFailure.unavailable();
                }
                forecastCapture = v.captureId();
            }
            if (v.intervalStart().isBefore(window.from()) || v.intervalEnd().isAfter(window.to())) {
                continue;
            }
            if (!v.intervalEnd().equals(v.intervalStart().plusSeconds(3600))
                    || v.intervalStart().getEpochSecond() % 3600 != 0 || candidates.put(v.intervalStart(), v) != null) {
                throw WeatherFailure.unavailable();
            }
        }
        BigDecimal sum = BigDecimal.ZERO;
        int valid = 0;
        Instant oldest = null, newest = null;
        var captures = new TreeSet<UUID>();
        var missing = new ArrayList<MissingInterval>();
        Instant t = window.from();
        long covered = 0;
        while (t.isBefore(window.to())) {
            Instant next = t.getEpochSecond() % 3600 == 0 && t.getNano() == 0
                    ? t.plusSeconds(3600)
                    : t.truncatedTo(ChronoUnit.HOURS).plusSeconds(3600);
            if (next.isAfter(window.to())) {
                next = window.to();
            }
            var v = candidates.get(t);
            boolean full = Duration.between(t, next).equals(Duration.ofHours(1));
            if (full && v != null && v.value() != null) {
                sum = sum.add(v.value());
                valid++;
                covered += 3600;
                captures.add(v.captureId());
                if (oldest == null || v.fetchedAt().isBefore(oldest)) {
                    oldest = v.fetchedAt();
                }
                if (newest == null || v.fetchedAt().isAfter(newest)) {
                    newest = v.fetchedAt();
                }
            } else {
                missing.add(new MissingInterval(t, next));
            }
            t = next;
        }
        long expected = Duration.between(window.from(), window.to()).getSeconds();
        boolean stale = oldest != null && oldest.plusSeconds(ageLimit).isBefore(knownAt);
        String status = valid == 0 ? "UNAVAILABLE" : covered < expected ? "PARTIAL" : stale ? "STALE" : "AVAILABLE";
        return new Summary(location.farmId(), location.revision(), currentLocation,
                new Source("OPEN_METEO", dataset, kind, dataset.requestedModel, null, null, "https://open-meteo.com/",
                        "MODEL_DERIVED_NOT_STATION_OBSERVATION"),
                "precipitation", "mm", requestedAsOf, knownAt, window.from(), window.to(),
                window.from().getEpochSecond() % 3600 == 0 && window.to().getEpochSecond() % 3600 == 0
                        && window.from().getNano() == 0 && window.to().getNano() == 0
                                ? "EXACT_UTC_HOUR"
                                : "UNALIGNED_NO_PRORATION",
                status, "AVAILABLE".equals(status) ? sum : null, valid == 0 ? null : sum,
                new Coverage(expected, covered, (int) ((expected + 3599) / 3600), valid, List.copyOf(missing)),
                new Freshness(oldest, newest, stale, ageLimit), List.copyOf(captures), "WX-SUM-1");
    }
}
