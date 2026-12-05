package ctu.project.duricare.weather;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.sun.net.httpserver.HttpServer;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;

import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.weather.client.WeatherHttpClient;
import ctu.project.duricare.weather.client.WeatherHttpTestAccess;
import ctu.project.duricare.weather.config.WeatherSettings;
import ctu.project.duricare.weather.repository.WeatherAcquisitionRepository;
import ctu.project.duricare.weather.repository.WeatherDatabase;
import ctu.project.duricare.weather.repository.WeatherJobRepository;
import ctu.project.duricare.weather.worker.WeatherWorker;

import static ctu.project.duricare.weather.dto.WeatherTypes.Dataset;
import static ctu.project.duricare.weather.dto.WeatherTypes.Window;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@IsolatedDatabaseTest
class WeatherHttpPoolIntegrationTest {
    @Test
    void blockedHttpLeavesOneConnectionPoolFreeAndLocationChangeFencesDelayedResponse() throws Exception {
        try (var f = new WeatherTestDatabase()) {
            var config = new HikariConfig();
            config.setJdbcUrl(System.getenv("IOTLAB_TEST_DB_URL"));
            config.setUsername("test_wx_runtime");
            config.setPassword("TEST_ONLY_WX_RUNTIME");
            config.setMaximumPoolSize(1);
            config.setMinimumIdle(1);
            config.setConnectionTimeout(1000);
            try (var pool = new HikariDataSource(config)) {
                var db = new WeatherDatabase(pool, f.schema);
                var jobs = new WeatherJobRepository(db, new WeatherAcquisitionRepository(db));
                long farm = f.farm();
                var loc = jobs.enroll(farm, 1, true);
                var w = new Window(Instant.parse("2026-11-01T00:00:00Z"), Instant.parse("2026-11-02T00:00:00Z"));
                jobs.enqueue(loc, Dataset.OPEN_METEO_ERA5_V1, "BACKFILL", w, "TEST:delayed", 1L);
                var entered = new CountDownLatch(1);
                var release = new CountDownLatch(1);
                var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
                var threads = Executors.newFixedThreadPool(2);
                server.setExecutor(threads);
                byte[] body = Files.readAllBytes(Path.of("docs/weather-001/c0-v2/fixtures/era5-one-day.json"));
                server.createContext("/fixture", x -> {
                    entered.countDown();
                    try {
                        release.await(4, TimeUnit.SECONDS);
                        x.sendResponseHeaders(200, body.length);
                        x.getResponseBody().write(body);
                    } catch (Exception ignored) {
                    } finally {
                        x.close();
                    }
                });
                server.start();
                URI uri = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/fixture");
                var http = WeatherHttpTestAccess.create(WeatherHttpTestAccess.bounded(), Clock.systemUTC(), uri, uri);
                try (var worker = new WeatherWorker(new WeatherSettings(true, false, true, false), jobs, http,
                        Clock.systemUTC())) {
                    var result = threads.submit(worker::processOne);
                    assertTrue(entered.await(3, TimeUnit.SECONDS));
                    assertEquals(0, pool.getHikariPoolMXBean().getActiveConnections());
                    assertEquals(1, db.jdbc.queryForObject("SELECT 1", Integer.class));
                    db.jdbc.update("UPDATE " + f.schema + ".farm SET latitude=11 WHERE id=?", farm);
                    release.countDown();
                    assertTrue(result.get(6, TimeUnit.SECONDS));
                    assertEquals(0,
                            db.jdbc.queryForObject("SELECT count(*) FROM " + f.schema + ".wx_capture", Integer.class));
                    assertEquals(0,
                            db.jdbc.queryForObject("SELECT next_chunk FROM " + f.schema + ".wx_job", Integer.class));
                } finally {
                    release.countDown();
                    server.stop(0);
                    threads.shutdownNow();
                }
            }
        }
    }
}
