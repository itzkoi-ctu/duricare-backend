package ctu.project.duricare.weather.service;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import ctu.project.duricare.weather.exception.WeatherFailure;

import static ctu.project.duricare.weather.dto.WeatherTypes.Dataset;
import static ctu.project.duricare.weather.dto.WeatherTypes.Location;
import static ctu.project.duricare.weather.dto.WeatherTypes.Window;

public final class WeatherPlanner {
    private WeatherPlanner() {
    }
    public static void coordinates(Double lat, Double lon) {
        if (lat == null || lon == null || !Double.isFinite(lat) || !Double.isFinite(lon) || Math.abs(lat) > 90
                || Math.abs(lon) > 180) {
            throw WeatherFailure.invalid("invalid_location");
        }
    }
    public static String coordinateHash(long farm, long revision, double lat, double lon) {
        coordinates(lat, lon);
        var prefix = ("WX-LOC-1:" + farm + ":" + revision + ":UTC:").getBytes(StandardCharsets.UTF_8);
        return WeatherJson.hash(ByteBuffer.allocate(prefix.length + 16).put(prefix).putDouble(lat == 0 ? 0 : lat)
                .putDouble(lon == 0 ? 0 : lon).array());
    }
    public static Instant day(Instant now) {
        return now.atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant();
    }
    public static List<Window> backfill(Dataset dataset, Instant from, Instant to, Instant now) {
        var w = new Window(from, to);
        var today = day(now);
        long days = Duration.between(from, to).toDays();
        if (!from.equals(day(from)) || !to.equals(day(to)) || days < 1 || days > 90 || to.isAfter(today)
                || (dataset == Dataset.OPEN_METEO_ERA5_V1 && to.isAfter(today.minus(6, ChronoUnit.DAYS)))
                || (dataset == Dataset.OPEN_METEO_FORECAST_V1 && from.isBefore(today.minus(3, ChronoUnit.DAYS)))) {
            throw WeatherFailure.invalid("invalid_range");
        }
        var chunks = new ArrayList<Window>();
        for (Instant a = w.from(); a.isBefore(w.to());) {
            var b = a.plus(7, ChronoUnit.DAYS);
            if (b.isAfter(w.to())) {
                b = w.to();
            }
            chunks.add(new Window(a, b));
            a = b;
        }
        return List.copyOf(chunks);
    }
    public static Map<String, String> parameters(Dataset dataset, Location loc, Window logical) {
        coordinates(loc.latitude(), loc.longitude());
        var p = new TreeMap<String, String>();
        p.put("latitude", Double.toString(loc.latitude()));
        p.put("longitude", Double.toString(loc.longitude()));
        p.put("models", dataset.requestedModel);
        p.put("hourly", "temperature_2m,relative_humidity_2m,weather_code,precipitation");
        p.put("timezone", "UTC");
        p.put("timeformat", "unixtime");
        p.put("temperature_unit", "celsius");
        p.put("precipitation_unit", "mm");
        if (dataset == Dataset.OPEN_METEO_ERA5_V1) {
            long seconds = Duration.between(logical.from(), logical.to()).toSeconds();
            if (!logical.from().equals(day(logical.from())) || !logical.to().equals(day(logical.to()))
                    || seconds < 86400 || seconds > 7 * 86400) {
                throw WeatherFailure.invalid("invalid_range");
            }
            p.put("start_date", logical.from().atZone(ZoneOffset.UTC).toLocalDate().toString());
            p.put("end_date", logical.to().atZone(ZoneOffset.UTC).toLocalDate().toString());
        } else {
            p.put("current", "temperature_2m,relative_humidity_2m,weather_code");
            p.put("past_days", "3");
            p.put("forecast_days", "4");
        }
        return Collections.unmodifiableMap(p);
    }
    public static Window summary(String direction, int hours, Instant asOf, Instant now) {
        boolean past = "PAST".equals(direction);
        if ((!past && !"FUTURE".equals(direction)) || (past ? hours != 24 && hours != 72 : hours != 48)) {
            throw WeatherFailure.invalid("invalid_range");
        }
        Instant anchor = asOf;
        if (anchor == null) {
            anchor = now.truncatedTo(ChronoUnit.HOURS);
            if (!past && !anchor.equals(now)) {
                anchor = anchor.plusSeconds(3600);
            }
        }
        if (past && anchor.isAfter(now)) {
            throw WeatherFailure.invalid("invalid_range");
        }
        return past
                ? new Window(anchor.minus(hours, ChronoUnit.HOURS), anchor)
                : new Window(anchor, anchor.plus(hours, ChronoUnit.HOURS));
    }
}
