package ctu.project.duricare.weather.client;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import tools.jackson.core.StreamReadConstraints;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.weather.exception.WeatherFailure;
import ctu.project.duricare.weather.service.WeatherJson;
import ctu.project.duricare.weather.service.WeatherPlanner;

import static ctu.project.duricare.weather.dto.WeatherTypes.Batch;
import static ctu.project.duricare.weather.dto.WeatherTypes.Dataset;
import static ctu.project.duricare.weather.dto.WeatherTypes.Kind;
import static ctu.project.duricare.weather.dto.WeatherTypes.Location;
import static ctu.project.duricare.weather.dto.WeatherTypes.Point;
import static ctu.project.duricare.weather.dto.WeatherTypes.Variable;
import static ctu.project.duricare.weather.dto.WeatherTypes.Window;

/** Upstream request envelope and logical time support are deliberately separate. */
public final class WeatherAdapter {
    public static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final JsonMapper JSON = JsonMapper
            .builder(JsonFactory.builder()
                    .streamReadConstraints(StreamReadConstraints.builder().maxNumberLength(64).maxNestingDepth(12)
                            .maxStringLength(1024).build())
                    .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build())
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

    public List<Batch> parse(byte[] bytes, Dataset dataset, Location location, Window logical, Instant started,
            Instant fetched) {
        if (bytes == null || bytes.length > MAX_BYTES || fetched.isBefore(started)) {
            throw WeatherFailure.invalid("invalid_payload");
        }
        try {
            JsonNode root = JSON.readTree(bytes), hourly = root.path("hourly"), units = root.path("hourly_units"),
                    times = hourly.path("time");
            if (!root.isObject() || !hourly.isObject() || !times.isArray() || times.size() > 1000 || times.isEmpty()) {
                throw bad();
            }
            if (!"unixtime".equals(units.path("time").asString())
                    || root.path("utc_offset_seconds").asInt(Integer.MIN_VALUE) != 0
                    || !Set.of("UTC", "GMT").contains(root.path("timezone").asString())) {
                throw bad();
            }
            for (Variable v : Variable.values()) {
                if (!v.upstreamUnit.equals(units.path(v.name()).asString()) || !hourly.path(v.name()).isArray()
                        || hourly.path(v.name()).size() != times.size()) {
                    throw bad();
                }
            }
            var names = new HashSet<String>();
            hourly.propertyNames().forEach(names::add);
            if (!names.equals(
                    Set.of("time", "temperature_2m", "relative_humidity_2m", "weather_code", "precipitation"))) {
                throw bad();
            }
            Instant envelopeStart = dataset == Dataset.OPEN_METEO_ERA5_V1
                    ? logical.from()
                    : WeatherPlanner.day(started).minusSeconds(3 * 86400);
            Instant envelopeEnd = dataset == Dataset.OPEN_METEO_ERA5_V1
                    ? logical.to().plusSeconds(86400)
                    : WeatherPlanner.day(started).plusSeconds(4 * 86400);
            if (dataset == Dataset.OPEN_METEO_ERA5_V1) {
                WeatherPlanner.parameters(dataset, location, logical);
            }
            var raw = new HashMap<Long, Integer>();
            long prior = Long.MIN_VALUE;
            for (int i = 0; i < times.size(); i++) {
                var n = times.get(i);
                if (!n.isIntegralNumber() || !n.canConvertToLong()) {
                    throw bad();
                }
                long t = n.asLong();
                if (t <= prior || t % 3600 != 0 || t < envelopeStart.getEpochSecond()
                        || t >= envelopeEnd.getEpochSecond()) {
                    throw bad();
                }
                prior = t;
                raw.put(t, i);
                for (Variable v : Variable.values()) {
                    number(hourly.path(v.name()).get(i), v);
                } // Validate discarded envelope too.
            }
            var grouped = new EnumMap<Kind, List<Point>>(Kind.class);
            for (Variable variable : Variable.values()) {
                Instant first = variable == Variable.precipitation ? logical.from().plusSeconds(3600) : logical.from();
                for (Instant t = first; variable == Variable.precipitation
                        ? !t.isAfter(logical.to())
                        : t.isBefore(logical.to()); t = t.plusSeconds(3600)) {
                    if (t.getEpochSecond() % 3600 != 0) {
                        throw bad();
                    }
                    Instant a = variable == Variable.precipitation ? t.minusSeconds(3600) : t;
                    Kind kind = dataset == Dataset.OPEN_METEO_ERA5_V1
                            ? Kind.REANALYSIS
                            : !a.isBefore(started)
                                    ? Kind.FORECAST
                                    : !t.isAfter(started) ? Kind.HISTORICAL_FORECAST : null;
                    if (kind == null) {
                        continue;
                    } // Straddling interval, never invented/prorated.
                    if (kind == Kind.REANALYSIS && t.isAfter(started)) {
                        throw bad();
                    }
                    Integer index = raw.get(t.getEpochSecond());
                    BigDecimal value = index == null ? null : number(hourly.path(variable.name()).get(index), variable);
                    grouped.computeIfAbsent(kind, k -> new ArrayList<>()).add(new Point(variable, a, t, value));
                }
            }
            if (dataset == Dataset.OPEN_METEO_FORECAST_V1 && !started.isBefore(logical.from())
                    && started.isBefore(logical.to())) {
                var current = root.path("current");
                var cu = root.path("current_units");
                if (!"unixtime".equals(cu.path("time").asString()) || !current.path("time").isIntegralNumber()) {
                    throw bad();
                }
                Instant t = Instant.ofEpochSecond(current.path("time").asLong());
                if (t.isAfter(started) || t.isBefore(started.minusSeconds(3600))) {
                    throw bad();
                }
                for (Variable v : List.of(Variable.temperature_2m, Variable.relative_humidity_2m,
                        Variable.weather_code)) {
                    if (!v.upstreamUnit.equals(cu.path(v.name()).asString())) {
                        throw bad();
                    }
                    grouped.computeIfAbsent(Kind.CURRENT_MODEL, k -> new ArrayList<>())
                            .add(new Point(v, t, t, number(current.path(v.name()), v)));
                }
            }
            Double lat = optional(root, "latitude"), lon = optional(root, "longitude"),
                    elevation = optional(root, "elevation");
            if (lat != null && Math.abs(lat) > 90 || lon != null && Math.abs(lon) > 180) {
                throw bad();
            }
            String bodyHash = WeatherJson.hash(bytes);
            String requestHash = WeatherJson.hash(WeatherJson.canonical(
                    Map.of("parameters", WeatherPlanner.parameters(dataset, location, logical), "logical", logical)));
            var batches = new ArrayList<Batch>();
            for (var entry : grouped.entrySet()) {
                var points = entry.getValue();
                boolean complete = points.stream().allMatch(p -> p.value() != null);
                batches.add(new Batch(entry.getKey(), dataset, logical, started, fetched,
                        dataset == Dataset.OPEN_METEO_ERA5_V1
                                ? logical.from().atZone(ZoneOffset.UTC).toLocalDate()
                                : null,
                        dataset == Dataset.OPEN_METEO_ERA5_V1
                                ? logical.to().atZone(ZoneOffset.UTC).toLocalDate()
                                : null,
                        lat, lon, elevation, root.path("timezone").asString(), 0, bodyHash, requestHash, points,
                        complete));
            }
            return List.copyOf(batches);
        } catch (WeatherFailure invalid) {
            throw invalid;
        } catch (RuntimeException invalid) {
            throw bad();
        }
    }
    private static BigDecimal number(JsonNode node, Variable variable) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        if (!node.isNumber()) {
            throw bad();
        }
        BigDecimal value;
        try {
            value = new BigDecimal(node.asString());
        } catch (NumberFormatException invalid) {
            throw bad();
        }
        return new Point(variable, Instant.EPOCH,
                variable == Variable.precipitation ? Instant.EPOCH.plusSeconds(3600) : Instant.EPOCH, value).value();
    }
    private static Double optional(JsonNode root, String name) {
        var node = root.path(name);
        if (node.isMissingNode() || node.isNull()) {
            return null;
        }
        if (!node.isNumber() || !Double.isFinite(node.asDouble())) {
            throw bad();
        }
        return node.asDouble();
    }
    private static WeatherFailure bad() {
        return WeatherFailure.invalid("invalid_payload");
    }
}
