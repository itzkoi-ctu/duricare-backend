package ctu.project.duricare.weather.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import ctu.project.duricare.weather.exception.WeatherFailure;
import ctu.project.duricare.weather.service.WeatherJson;

public final class WeatherTypes {
    private WeatherTypes() {
    }
    public enum Kind {
        CURRENT_MODEL, FORECAST, HISTORICAL_FORECAST, REANALYSIS
    }
    public enum Dataset {
        OPEN_METEO_FORECAST_V1("best_match"), OPEN_METEO_ERA5_V1("era5");
        public final String requestedModel;
        Dataset(String model) {
            requestedModel = model;
        }
    }
    public enum Variable {
        temperature_2m("celsius", "°C"), relative_humidity_2m("percent", "%"), weather_code("wmo_code",
                "wmo code"), precipitation("mm", "mm");
        public final String unit, upstreamUnit;
        Variable(String unit, String upstreamUnit) {
            this.unit = unit;
            this.upstreamUnit = upstreamUnit;
        }
    }
    public record Location(UUID id, long farmId, long revision, double latitude, double longitude, boolean enrolled) {
    }
    public record Window(Instant from, Instant to) {
        public Window {
            if (from == null || to == null || !from.isBefore(to)) {
                throw WeatherFailure.invalid("invalid_range");
            }
        }
    }
    public record Point(Variable variable, Instant start, Instant end, BigDecimal value) {
        public Point {
            if (variable == null || start == null || end == null) {
                throw WeatherFailure.invalid("invalid_payload");
            }
            if (variable == Variable.precipitation ? !end.equals(start.plusSeconds(3600)) : !end.equals(start)) {
                throw WeatherFailure.invalid("invalid_payload");
            }
            if (value != null) {
                value = value.signum() == 0 ? BigDecimal.ZERO : value.stripTrailingZeros();
                if (value.scale() > 12 || value.precision() > 32
                        || value.abs().compareTo(new BigDecimal("1000000000000")) >= 0
                        || (variable == Variable.precipitation && value.signum() < 0)
                        || (variable == Variable.relative_humidity_2m
                                && (value.signum() < 0 || value.compareTo(new BigDecimal("100")) > 0))
                        || (variable == Variable.weather_code && (value.scale() > 0 || value.signum() < 0
                                || value.compareTo(new BigDecimal("99")) > 0))) {
                    throw WeatherFailure.invalid("invalid_payload");
                }
            }
        }
        public String support() {
            return variable == Variable.precipitation ? "PRECEDING_HOUR" : "INSTANT";
        }
        public String status() {
            return value == null ? "MISSING" : "PRESENT";
        }
        public String contentHash() {
            return WeatherJson.hash(WeatherJson.canonical(List.of(variable.name(), variable.unit, start.toString(),
                    end.toString(), status(), value == null ? "MISSING" : value)));
        }
    }
    public record Batch(Kind kind, Dataset dataset, Window window, Instant requestStartedAt, Instant fetchedAt,
            LocalDate requestStartDate, LocalDate requestEndDateInclusive, Double gridLatitude, Double gridLongitude,
            Double elevation, String returnedTimezone, Integer offset, String payloadHash, String requestHash,
            List<Point> points, boolean complete) {
        public Batch {
            points = List.copyOf(points);
        }
        public String contentHash() {
            return WeatherJson.hash(WeatherJson.canonical(points));
        }
    }
    public record StoredValue(UUID valueId, UUID captureId, long farmId, long locationRevision, Kind kind,
            Dataset datasetKey, Variable variable, String unit, Instant intervalStart, Instant intervalEnd,
            String timeSupport, BigDecimal value, String status, Instant fetchedAt, Instant providerIssuedAt,
            String contentHash) {
    }
    public record Forecast(UUID captureId, Instant fetchedAt, Instant providerIssuedAt, String returnedModel, Kind kind,
            Dataset datasetKey, long locationRevision, Instant targetFrom, Instant targetTo, String payloadSha256,
            List<StoredValue> values) {
    }
    public record MissingInterval(Instant start, Instant end) {
    }
    public record Coverage(long expectedSeconds, long coveredSeconds, int expectedSlots, int validSlots,
            List<MissingInterval> missingIntervals) {
    }
    public record Freshness(Instant oldestFetchedAt, Instant newestFetchedAt, boolean isStale, long maxAgeSeconds) {
    }
    public record Source(String provider, Dataset datasetKey, Kind kind, String requestedModel, String returnedModel,
            Instant providerIssuedAt, String attribution, String dataBasis) {
    }
    public record Summary(long farmId, long locationRevision, boolean currentLocation, Source source, String variable,
            String unit, Instant requestedAsOf, Instant knownAt, Instant windowStart, Instant windowEnd,
            String alignment, String status, BigDecimal totalMm, BigDecimal knownSumMm, Coverage coverage,
            Freshness freshness, List<UUID> captureIds, String algorithmVersion) {
    }
    public record Page<T>(List<T> items, PageInfo page) {
    }
    public record PageInfo(int limit, String nextCursor, Instant knownAt, UUID querySnapshotId, String selectionSha256,
            Instant expiresAt, boolean currentLocation) {
    }
}
