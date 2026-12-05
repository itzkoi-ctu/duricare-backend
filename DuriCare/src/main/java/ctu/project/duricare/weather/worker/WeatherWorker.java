package ctu.project.duricare.weather.worker;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import ctu.project.duricare.weather.client.WeatherAdapter;
import ctu.project.duricare.weather.client.WeatherHttpClient;
import ctu.project.duricare.weather.config.WeatherSettings;
import ctu.project.duricare.weather.exception.WeatherFailure;
import ctu.project.duricare.weather.repository.WeatherJobRepository;
import ctu.project.duricare.weather.service.WeatherPlanner;

import static ctu.project.duricare.weather.dto.WeatherTypes.Dataset;
import static ctu.project.duricare.weather.dto.WeatherTypes.Window;

/** Two synchronous HTTP workers, no executor queue; DB leases/budgets bound every attempt. */
public final class WeatherWorker implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(WeatherWorker.class);
    private record Flight(WeatherJobRepository.Lease lease, AtomicBoolean valid) {
    }
    private final WeatherSettings settings;
    private final WeatherJobRepository jobs;
    private final WeatherHttpClient client;
    private final Clock clock;
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS,
            new SynchronousQueue<>(), r -> {
                var t = new Thread(r, "weather-http-worker");
                t.setDaemon(true);
                return t;
            }, new ThreadPoolExecutor.AbortPolicy());
    private final ConcurrentHashMap<UUID, Flight> active = new ConcurrentHashMap<>();
    private final AtomicBoolean running = new AtomicBoolean(true);
    public WeatherWorker(WeatherSettings settings, WeatherJobRepository jobs, WeatherHttpClient client, Clock clock) {
        this.settings = settings;
        this.jobs = jobs;
        this.client = client;
        this.clock = clock;
    }
    @Scheduled(fixedDelay = 1000, initialDelay = 1000)
    public void tick() {
        if (!running.get()) {
            return;
        }
        for (int i = 0; i < 2; i++) {
            try {
                workers.execute(this::processOne);
            } catch (RejectedExecutionException busy) {
                break;
            }
        }
    }
    @Scheduled(fixedDelay = 15000, initialDelay = 15000)
    public void heartbeat() {
        for (var f : active.values()) {
            if (!jobs.heartbeat(f.lease())) {
                f.valid().set(false);
            }
        }
    }
    @Scheduled(fixedDelay = 60000, initialDelay = 1000)
    public void plan() {
        if (!running.get() || !settings.collector()) {
            return;
        }
        try {
            Instant now = Instant.now(clock), today = WeatherPlanner.day(now), hour = now.truncatedTo(ChronoUnit.HOURS);
            for (var l : jobs.enrolled()) {
                jobs.enqueue(l, Dataset.OPEN_METEO_FORECAST_V1, "POLL",
                        new Window(today.minus(3, ChronoUnit.DAYS), today.plus(4, ChronoUnit.DAYS).minusSeconds(3600)),
                        "POLL:" + l.farmId() + ":" + l.revision() + ":" + hour, null);
                jobs.enqueue(l, Dataset.OPEN_METEO_ERA5_V1, "RECONCILE",
                        new Window(today.minus(30, ChronoUnit.DAYS), today.minus(6, ChronoUnit.DAYS)),
                        "RECONCILE:" + l.farmId() + ":" + l.revision() + ":" + today, null);
            }
        } catch (RuntimeException unavailable) {
            log.warn("Weather planning unavailable");
        }
    }
    public boolean processOne() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalTransactionStateException("Weather worker must not inherit a transaction");
        }
        if (!running.get()) {
            return false;
        }
        WeatherJobRepository.Lease lease;
        try {
            lease = jobs.claim(settings.collector(), settings.backfill());
        } catch (RuntimeException unavailable) {
            return false;
        }
        if (lease == null) {
            return false;
        }
        var flight = new Flight(lease, new AtomicBoolean(true));
        active.put(lease.owner(), flight);
        String stage = "FETCH";
        try {
            var response = client.fetch(lease.dataset(), lease.location(), lease.window());
            if (!running.get() || !flight.valid().get()) {
                return true;
            }
            stage = "PARSE";
            var batches = new WeatherAdapter().parse(response.body(), lease.dataset(), lease.location(), lease.window(),
                    response.startedAt(), response.fetchedAt());
            stage = "COMMIT";
            jobs.complete(lease, batches, response.body().length);
        } catch (WeatherHttpClient.Failure failure) {
            failure(lease, failure.code, failure.retry, failure.retryAfter);
        } catch (DataAccessException | TransactionException unavailable) {
            log.warn(
                    "Weather operation unavailable job={} stage={} exception={}; lease recovery retains reserved attempt",
                    lease.jobId(), stage, unavailable.getClass().getSimpleName());
        } catch (WeatherFailure failure) {
            failure(lease,
                    "lease_lost".equals(failure.code())
                            ? "LEASE_LOST"
                            : "location_changed".equals(failure.code()) ? "LOCATION_CHANGED" : "INVALID_PAYLOAD",
                    false, null);
        } catch (RuntimeException failure) {
            log.warn(
                    "Weather operation unexpected job={} stage={} exception={}; lease recovery retains reserved attempt",
                    lease.jobId(), stage, failure.getClass().getSimpleName());
        } finally {
            active.remove(lease.owner(), flight);
        }
        return true;
    }
    private void failure(WeatherJobRepository.Lease lease, String code, boolean retry, Integer after) {
        if (!running.get()) {
            return;
        }
        try {
            jobs.failed(lease, code, retry, after);
        } catch (RuntimeException lost) {
            log.debug("Weather attempt discarded job={} code={}", lease.jobId(), code);
        }
    }
    @Override
    @PreDestroy
    public void close() {
        running.set(false);
        for (var f : active.values()) {
            f.valid().set(false);
        }
        workers.shutdownNow();
    }
}
