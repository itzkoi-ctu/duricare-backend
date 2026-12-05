package ctu.project.duricare.weather.client;

import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Set;

import org.springframework.http.HttpMethod;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.ResponseErrorHandler;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import ctu.project.duricare.weather.service.WeatherPlanner;

import static ctu.project.duricare.weather.dto.WeatherTypes.Dataset;
import static ctu.project.duricare.weather.dto.WeatherTypes.Location;
import static ctu.project.duricare.weather.dto.WeatherTypes.Window;

public class WeatherHttpClient {
    public record Response(byte[] body, Instant startedAt, Instant fetchedAt) {
    }
    public static final class Failure extends RuntimeException {
        public final String code;
        public final boolean retry;
        public final Integer retryAfter;
        public Failure(String code, boolean retry, Integer retryAfter) {
            super(code);
            this.code = code;
            this.retry = retry;
            this.retryAfter = retryAfter;
        }
    }
    private final RestTemplate http;
    private final Clock clock;
    private final URI forecast, archive;
    public WeatherHttpClient(Clock clock) {
        this(bounded(clock), clock, URI.create("https://api.open-meteo.com/v1/forecast"),
                URI.create("https://archive-api.open-meteo.com/v1/archive"));
    }
    WeatherHttpClient(RestTemplate http, Clock clock, URI forecast, URI archive) {
        this.http = http;
        this.clock = clock;
        this.forecast = forecast;
        this.archive = archive;
    }
    static RestTemplate bounded() {
        return bounded(Clock.systemUTC());
    }
    static RestTemplate bounded(Clock clock) {
        var f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(3000);
        f.setReadTimeout(5000);
        var client = new RestTemplate(f);
        // Default error handling buffers the entire upstream error body. Only status
        // and Retry-After are needed; never retain an unbounded or sensitive body.
        client.setErrorHandler(new ResponseErrorHandler() {
            @Override
            public boolean hasError(ClientHttpResponse response) throws IOException {
                return response.getStatusCode().isError();
            }
            @Override
            public void handleError(URI uri, HttpMethod method, ClientHttpResponse response) throws IOException {
                int status = response.getStatusCode().value();
                boolean retry = Set.of(429, 502, 503, 504).contains(status);
                throw new Failure(retry ? "HTTP_RETRYABLE" : "HTTP_TERMINAL", retry,
                        retryAfter(response.getHeaders().getFirst("Retry-After"), Instant.now(clock)));
            }
        });
        return client;
    }
    public Response fetch(Dataset dataset, Location location, Window logical) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalTransactionStateException("Weather HTTP requires a transaction-free caller");
        }
        var uri = UriComponentsBuilder.fromUri(dataset == Dataset.OPEN_METEO_ERA5_V1 ? archive : forecast);
        WeatherPlanner.parameters(dataset, location, logical).forEach(uri::queryParam);
        Instant started = Instant.now(clock);
        try {
            byte[] body = http.execute(uri.build().encode().toUri(), HttpMethod.GET, null, response -> {
                if (response.getHeaders().getContentLength() > WeatherAdapter.MAX_BYTES) {
                    throw new Failure("INVALID_PAYLOAD", false, null);
                }
                byte[] bytes = response.getBody().readNBytes(WeatherAdapter.MAX_BYTES + 1);
                if (bytes.length > WeatherAdapter.MAX_BYTES) {
                    throw new Failure("INVALID_PAYLOAD", false, null);
                }
                return bytes;
            });
            if (body == null) {
                throw new Failure("INVALID_PAYLOAD", false, null);
            }
            return new Response(body, started, Instant.now(clock));
        } catch (Failure safe) {
            throw safe;
        } catch (RestClientResponseException failure) {
            int status = failure.getStatusCode().value();
            boolean retry = Set.of(429, 502, 503, 504).contains(status);
            throw new Failure(retry ? "HTTP_RETRYABLE" : "HTTP_TERMINAL", retry, retryAfter(
                    failure.getResponseHeaders() == null ? null : failure.getResponseHeaders().getFirst("Retry-After"),
                    Instant.now(clock)));
        } catch (ResourceAccessException failure) {
            throw new Failure("TRANSPORT_TIMEOUT", true, null);
        } catch (RestClientException failure) {
            throw new Failure("HTTP_TERMINAL", false, null);
        }
    }
    static Integer retryAfter(String header, Instant now) {
        if (header == null) {
            return null;
        }
        try {
            return Math.max(0, Math.min(60, Integer.parseInt(header.strip())));
        } catch (NumberFormatException invalid) {
            try {
                return (int) Math.max(0,
                        Math.min(60,
                                Duration.between(now,
                                        ZonedDateTime.parse(header, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant())
                                        .getSeconds()));
            } catch (RuntimeException bad) {
                return null;
            }
        }
    }
}
