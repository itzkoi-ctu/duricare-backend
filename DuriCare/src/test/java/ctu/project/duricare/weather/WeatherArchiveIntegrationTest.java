package ctu.project.duricare.weather;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.weather.client.WeatherHttpClient;
import ctu.project.duricare.weather.client.WeatherHttpTestAccess;
import ctu.project.duricare.weather.config.WeatherSettings;
import ctu.project.duricare.weather.repository.WeatherAcquisitionRepository;
import ctu.project.duricare.weather.repository.WeatherJobRepository;
import ctu.project.duricare.weather.service.WeatherJson;
import ctu.project.duricare.weather.service.WeatherPlanner;
import ctu.project.duricare.weather.worker.WeatherWorker;

import static ctu.project.duricare.weather.dto.WeatherTypes.Dataset;
import static ctu.project.duricare.weather.dto.WeatherTypes.Window;
import static org.junit.jupiter.api.Assertions.assertEquals;

@IsolatedDatabaseTest
class WeatherArchiveIntegrationTest {
    @Test
    void ninetyDayBackfillCompletesThirteenRealLocalHttpChunksWithoutResettingBudget() throws Exception {
        try (var f = new WeatherTestDatabase()) {
            var jobs = new WeatherJobRepository(f.db, new WeatherAcquisitionRepository(f.db));
            var loc = jobs.enroll(f.farm(), 1, true);
            var end = WeatherPlanner.day(f.db.now()).minusSeconds(6 * 86400);
            var range = new Window(end.minusSeconds(90 * 86400), end);
            UUID job = jobs.enqueue(loc, Dataset.OPEN_METEO_ERA5_V1, "BACKFILL", range, "TEST:90days", 1L);
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            var calls = new AtomicInteger();
            var rawHours = new AtomicInteger();
            server.createContext("/archive", x -> {
                var args = new HashMap<String, String>();
                for (String pair : x.getRequestURI().getRawQuery().split("&")) {
                    var p = pair.split("=", 2);
                    args.put(p[0], URLDecoder.decode(p[1], StandardCharsets.UTF_8));
                }
                var from = LocalDate.parse(args.get("start_date")).atStartOfDay(ZoneOffset.UTC).toInstant();
                var to = LocalDate.parse(args.get("end_date")).plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
                var time = new ArrayList<Long>();
                var rain = new ArrayList<Integer>();
                for (var t = from; t.isBefore(to); t = t.plusSeconds(3600)) {
                    time.add(t.getEpochSecond());
                    rain.add(1);
                }
                calls.incrementAndGet();
                rawHours.addAndGet(time.size());
                var hourly = Map.of("time", time, "temperature_2m", Collections.nCopies(time.size(), 29),
                        "relative_humidity_2m", Collections.nCopies(time.size(), 70), "weather_code",
                        Collections.nCopies(time.size(), 3), "precipitation", rain);
                byte[] body = WeatherJson
                        .json(Map.of("latitude", 10, "longitude", 105, "timezone", "UTC", "utc_offset_seconds", 0,
                                "hourly_units",
                                Map.of("time", "unixtime", "temperature_2m", "°C", "relative_humidity_2m", "%",
                                        "weather_code", "wmo code", "precipitation", "mm"),
                                "hourly", hourly))
                        .getBytes(StandardCharsets.UTF_8);
                x.sendResponseHeaders(200, body.length);
                x.getResponseBody().write(body);
                x.close();
            });
            server.start();
            URI endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/archive");
            try (var worker = new WeatherWorker(
                    new WeatherSettings(true, false, true, false), jobs, WeatherHttpTestAccess
                            .create(WeatherHttpTestAccess.bounded(), Clock.systemUTC(), endpoint, endpoint),
                    Clock.systemUTC())) {
                long deadline = System.nanoTime() + 180_000_000_000L;
                while (System.nanoTime() < deadline) {
                    if ("SUCCEEDED".equals(f.db.jdbc.queryForObject(
                            "SELECT state FROM " + f.schema + ".wx_job WHERE id=?", String.class, job))) {
                        break;
                    }
                    if (!worker.processOne()) {
                        Thread.sleep(200);
                    }
                }
                assertEquals("SUCCEEDED", f.db.jdbc
                        .queryForObject("SELECT state FROM " + f.schema + ".wx_job WHERE id=?", String.class, job));
                assertEquals(13, calls.get());
                assertEquals(2472, rawHours.get());
                assertEquals(13, f.db.jdbc.queryForObject("SELECT next_chunk FROM " + f.schema + ".wx_job WHERE id=?",
                        Integer.class, job));
                assertEquals(13,
                        f.db.jdbc.queryForObject("SELECT count(*) FROM " + f.schema + ".wx_attempt", Integer.class));
                assertEquals(2160,
                        f.db.jdbc.queryForObject(
                                "SELECT count(*) FROM " + f.schema + ".wx_capture_value WHERE variable='precipitation'",
                                Integer.class));
                assertEquals(2160, f.db.jdbc.queryForObject("SELECT count(DISTINCT interval_end) FROM " + f.schema
                        + ".wx_capture_value WHERE variable='precipitation'", Integer.class));
                assertEquals(end,
                        f.db.jdbc
                                .queryForObject("SELECT max(interval_end) FROM " + f.schema
                                        + ".wx_capture_value WHERE variable='precipitation'", Timestamp.class)
                                .toInstant());
            } finally {
                server.stop(0);
            }
        }
    }
}
