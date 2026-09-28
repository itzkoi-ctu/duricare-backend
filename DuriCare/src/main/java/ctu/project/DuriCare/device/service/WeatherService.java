package ctu.project.DuriCare.device.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import ctu.project.DuriCare.device.dto.WeatherResponse;
import ctu.project.DuriCare.device.entity.Farm;
import lombok.extern.slf4j.Slf4j;

@Service
@Slf4j
public class WeatherService {
    private static final Duration DEFAULT_TTL = Duration.ofMinutes(10);

    private final RestTemplate restTemplate;
    private final Duration cacheTtl;
    private final Clock clock;
    private final Map<Long, CachedWeather> cache = new ConcurrentHashMap<>();

    public WeatherService() {
        this(new RestTemplate(), DEFAULT_TTL, Clock.systemUTC());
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
        if (farm == null || farm.getLatitude() == null || farm.getLongitude() == null) {
            log.debug("Cannot fetch weather: farm is null or missing latitude/longitude coordinates");
            return null;
        }

        Long farmId = farm.getId() != null ? farm.getId() : 0L;
        Instant now = Instant.now(clock);

        CachedWeather cached = cache.get(farmId);
        if (cached != null && now.isBefore(cached.expiresAt())) {
            log.debug("Returning cached weather for farm {} (expires in {}s)",
                    farmId, Duration.between(now, cached.expiresAt()).toSeconds());
            return cached.data();
        }

        try {
            WeatherResponse fetched = fetchFromOpenMeteo(farm, now);
            if (fetched != null) {
                cache.put(farmId, new CachedWeather(fetched, now.plus(cacheTtl)));
                return fetched;
            }
        } catch (Exception exception) {
            log.warn("Failed to fetch weather from Open-Meteo for farm {} (lat={}, lon={}): {}",
                    farmId, farm.getLatitude(), farm.getLongitude(), exception.getMessage());
        }

        // Return the last cached value if available, or null; never throw
        return cached != null ? cached.data() : null;
    }

    private WeatherResponse fetchFromOpenMeteo(Farm farm, Instant fetchedAt) {
        String url = "https://api.open-meteo.com/v1/forecast"
                + "?latitude=" + farm.getLatitude()
                + "&longitude=" + farm.getLongitude()
                + "&current=temperature_2m,relative_humidity_2m,weather_code"
                + "&daily=precipitation_probability_max,precipitation_sum"
                + "&forecast_days=2"
                + "&timezone=auto";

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

        return new WeatherResponse(
                temperature,
                humidity,
                weatherCode,
                precipitationProbabilityToday,
                expectedRainMm48h,
                fetchedAt,
                WeatherResponse.DEFAULT_SOURCE);
    }

    private Map<?, ?> asMap(Object value) {
        return value instanceof Map<?, ?> map ? map : Map.of();
    }

    private Double asDouble(Object value) {
        return value instanceof Number number ? number.doubleValue() : null;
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
        int days = Math.min(values.size(), 2);
        for (int index = 0; index < days; index++) {
            Double val = asDouble(values.get(index));
            if (val != null) {
                total += val;
            }
        }
        return Math.round(total * 100.0) / 100.0;
    }

    public void clearCache() {
        cache.clear();
    }

    private record CachedWeather(WeatherResponse data, Instant expiresAt) {
    }
}
