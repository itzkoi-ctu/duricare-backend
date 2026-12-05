package ctu.project.duricare.weather.client;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;

import org.springframework.web.client.RestTemplate;

/** Test-only access to the package-private loopback transport seam. */
public final class WeatherHttpTestAccess {
    private WeatherHttpTestAccess() {
    }
    public static WeatherHttpClient create(RestTemplate http, Clock clock, URI forecast, URI archive) {
        return new WeatherHttpClient(http, clock, forecast, archive);
    }
    public static RestTemplate bounded() {
        return WeatherHttpClient.bounded();
    }
    public static RestTemplate bounded(Clock clock) {
        return WeatherHttpClient.bounded(clock);
    }
    public static Integer retryAfter(String header, Instant now) {
        return WeatherHttpClient.retryAfter(header, now);
    }
}
