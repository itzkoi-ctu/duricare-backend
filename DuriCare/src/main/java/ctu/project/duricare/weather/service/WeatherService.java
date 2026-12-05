package ctu.project.duricare.weather.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.weather.dto.WeatherResponse;

@Service
@Slf4j
public class WeatherService {
    private static final Duration DEFAULT_TTL = Duration.ofMinutes(10);
    static final int CONNECT_TIMEOUT_MS = 3000;
    static final int READ_TIMEOUT_MS = 5000;
    static final int FOLLOWER_WAIT_MS = 2000;
    static final int MAX_CONCURRENT_FETCHES = 8;

    private final RestTemplate restTemplate;
    private final Duration cacheTtl;
    private final Clock clock;
    private final Map<Long, CachedWeather> cache = new ConcurrentHashMap<>();
    private final Map<Long, Flight> inFlight = new ConcurrentHashMap<>();
    private final Semaphore fetchSlots = new Semaphore(MAX_CONCURRENT_FETCHES);

    public WeatherService() {
        this(boundedRestTemplate(), DEFAULT_TTL, Clock.systemUTC());
    }

    static RestTemplate boundedRestTemplate() {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(CONNECT_TIMEOUT_MS);
        factory.setReadTimeout(READ_TIMEOUT_MS);
        return new RestTemplate(factory);
    }

    public WeatherService(RestTemplate restTemplate) {
        this(restTemplate, DEFAULT_TTL, Clock.systemUTC());
    }

    public WeatherService(RestTemplate restTemplate, Duration cacheTtl, Clock clock) {
        this.restTemplate = restTemplate;
        this.cacheTtl = cacheTtl;
        this.clock = clock;
    }

    public WeatherResponse getForFarm(Farm farm) {
        return getForLocation(
                farm == null ? null : new Location(farm.getId(), farm.getLatitude(), farm.getLongitude()));
    }

    /** Immutable scalar snapshot; never retain a managed Farm during network work. */
    public record Location(Long farmId, Double latitude, Double longitude) {
    }

    public WeatherResponse getForLocation(Location location) {
        if (location == null || location.latitude() == null || location.longitude() == null) {
            log.debug("Cannot fetch weather: farm is null or missing latitude/longitude coordinates");
            return null;
        }

        Long farmId = location.farmId() != null ? location.farmId() : 0L;
        Instant now = Instant.now(clock);

        CachedWeather cached = cache.get(farmId);
        if (cached != null && !cached.location().equals(location)) {
            cached = null;
        }
        if (cached != null && now.isBefore(cached.expiresAt())) {
            log.debug("Returning cached weather for farm {} (expires in {}s)", farmId,
                    Duration.between(now, cached.expiresAt()).toSeconds());
            return cached.data();
        }

        Flight mine = new Flight(location, new CompletableFuture<>());
        Flight existing = inFlight.putIfAbsent(farmId, mine);
        if (existing != null) {
            // A coordinate edit must never inherit another location's result.
            if (!existing.location().equals(location)) {
                return cached != null ? cached.data() : null;
            }
            try {
                return existing.result().get(FOLLOWER_WAIT_MS, TimeUnit.MILLISECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return cached != null ? cached.data() : null;
            } catch (ExecutionException | TimeoutException failure) {
                return cached != null ? cached.data() : null;
            }
        }
        WeatherResponse result = cached != null ? cached.data() : null;
        boolean acquired = false;
        try {
            // No executor or queue: overload degrades immediately to optional stale/null weather.
            acquired = fetchSlots.tryAcquire();
            if (!acquired) {
                return result;
            }
            // Close the cache-check/flight-registration race after a preceding owner completed.
            CachedWeather latest = cache.get(farmId);
            if (latest != null && latest.location().equals(location) && now.isBefore(latest.expiresAt())) {
                result = latest.data();
                return result;
            }
            WeatherResponse fetched = fetchFromOpenMeteo(location, now);
            if (fetched != null) {
                cache.put(farmId, new CachedWeather(location, fetched, now.plus(cacheTtl)));
                result = fetched;
            }
        } catch (Exception exception) {
            log.warn("Weather unavailable for farm {} ({})", farmId, exception.getClass().getSimpleName());
        } finally {
            if (acquired) {
                fetchSlots.release();
            }
            mine.result().complete(result);
            inFlight.remove(farmId, mine);
        }

        // Return the last cached value if available, or null; never throw
        return result;
    }

    private WeatherResponse fetchFromOpenMeteo(Location location, Instant fetchedAt) {
        String url = "https://api.open-meteo.com/v1/forecast" + "?latitude=" + location.latitude() + "&longitude="
                + location.longitude() + "&current=temperature_2m,relative_humidity_2m,weather_code"
                + "&daily=precipitation_probability_max,precipitation_sum" + "&forecast_days=2" + "&timezone=auto";

        Map<?, ?> response = restTemplate.getForObject(url, Map.class);
        if (response == null) {
            return null;
        }

        Map<?, ?> current = asMap(response.get("current"));
        Map<?, ?> daily = asMap(response.get("daily"));

        Double temperature = asDouble(current.get("temperature_2m"));
        Double humidity = asDouble(current.get("relative_humidity_2m"));
        Integer weatherCode = asInteger(current.get("weather_code"));

        Integer precipitationProbabilityToday = firstAsInteger(daily.get("precipitation_probability_max"));
        Double expectedRainMm48h = sumNextTwoDays(daily.get("precipitation_sum"));
        if (temperature == null && humidity == null && weatherCode == null && precipitationProbabilityToday == null
                && expectedRainMm48h == null) {
            return null;
        }

        return new WeatherResponse(temperature, humidity, weatherCode, precipitationProbabilityToday, expectedRainMm48h,
                fetchedAt, WeatherResponse.DEFAULT_SOURCE);
    }

    private Map<?, ?> asMap(Object value) {
        return value instanceof Map<?, ?> map ? map : Map.of();
    }

    private Double asDouble(Object value) {
        return value instanceof Number number && Double.isFinite(number.doubleValue()) ? number.doubleValue() : null;
    }

    private Integer asInteger(Object value) {
        return value instanceof Number number ? number.intValue() : null;
    }

    private Integer firstAsInteger(Object value) {
        if (value instanceof List<?> list && !list.isEmpty()) {
            return asInteger(list.get(0));
        }
        return null;
    }

    private Double sumNextTwoDays(Object precipitationValues) {
        if (!(precipitationValues instanceof List<?> values) || values.isEmpty()) {
            return null;
        }

        double total = 0;
        boolean observed = false;
        int days = Math.min(values.size(), 2);
        for (int index = 0; index < days; index++) {
            Double val = asDouble(values.get(index));
            if (val != null) {
                total += val;
                observed = true;
            }
        }
        return observed ? Math.round(total * 100.0) / 100.0 : null;
    }

    public void clearCache() {
        cache.clear();
    }

    private record CachedWeather(Location location, WeatherResponse data, Instant expiresAt) {
    }
    private record Flight(Location location, CompletableFuture<WeatherResponse> result) {
    }
}
