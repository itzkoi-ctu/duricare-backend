package ctu.project.duricare.telemetry.iotlab.client;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;
import ctu.project.duricare.telemetry.iotlab.dto.IotLabTimeWindow;
import ctu.project.duricare.telemetry.iotlab.exception.IotLabException;

@Component
public class IotLabClient {
    private final IotLabProperties properties;
    private final HttpClient http;
    private final ObjectMapper json;
    private final Clock clock;
    private String token;
    private Instant renewAt = Instant.MIN;

    public record Observation(String dataStreamId, String id, String result, String resultTime) {
    }

    public record RequestMetadata(List<Long> streamIds, Instant from, Instant to, int top, int skip, int httpStatus) {
    }

    public record Page(long count, List<Observation> rows, RequestMetadata request) {
    }

    public record StationStream(long streamId, long sensorId) {
    }

    public IotLabClient(IotLabProperties properties, @Qualifier("iotLabHttpClient") HttpClient http, ObjectMapper json,
            @Qualifier("iotLabClock") Clock clock) {
        this.properties = properties;
        this.http = http;
        this.json = json;
        this.clock = clock;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private synchronized String accessToken() {
        if (token != null && clock.instant().isBefore(renewAt)) {
            return token;
        }
        properties.validateForUse();
        String body = "client_id=" + encode(properties.getClientId()) + "&grant_type=password&username="
                + encode(properties.getUsername()) + "&password=" + encode(properties.getPassword());
        Instant requestedAt = clock.instant();
        var response = send(HttpRequest.newBuilder(URI.create(properties.getAuthUrl()))
                .timeout(properties.getRequestTimeout()).header("Content-Type", "application/x-www-form-urlencoded")
                .header("Accept", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build());
        if (response.statusCode() != 200) {
            throw new IotLabException("AUTH_HTTP_FAILURE");
        }
        var payload = parseJson(response.body());
        var access = payload.get("access_token");
        var expires = payload.get("expires_in");
        if (access == null || !access.isString() || access.asString().length() > 16384
                || !access.asString().matches("[-A-Za-z0-9._~+/]+=*") || expires == null || !expires.isIntegralNumber()
                || expires.asLong() <= 0 || expires.asLong() > 86400) {
            throw new IotLabException("AUTH_RESPONSE_INVALID");
        }
        token = access.asString();
        renewAt = requestedAt.plusSeconds(Math.max(0, expires.asLong() - 60));
        return token;
    }

    private synchronized void invalidate(String used) {
        if (Objects.equals(token, used)) {
            token = null;
            renewAt = Instant.MIN;
        }
    }

    private HttpResponse<String> authorized(URI uri, String body) {
        for (int attempt = 0; attempt < 2; attempt++) {
            String used = accessToken();
            HttpRequest.Builder builder = HttpRequest.newBuilder(uri).timeout(properties.getRequestTimeout())
                    .header("Authorization", "Bearer " + used).header("Accept", "application/json");
            if (body != null) {
                builder.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body));
            } else {
                builder.GET();
            }
            var response = send(builder.build());
            if (response.statusCode() == 401) {
                invalidate(used);
                if (attempt == 0) {
                    continue;
                }
                throw new IotLabException("API_UNAUTHORIZED_AFTER_RETRY");
            }
            return response;
        }
        throw new IotLabException("API_UNAUTHORIZED_AFTER_RETRY");
    }

    private HttpResponse<String> send(HttpRequest request) {
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IotLabException("REQUEST_INTERRUPTED");
        } catch (HttpTimeoutException timeout) {
            throw new IotLabException("REQUEST_TIMEOUT");
        } catch (Exception failure) {
            throw new IotLabException("REQUEST_FAILED");
        }
    }

    private JsonNode parseJson(String body) {
        try {
            if (body.length() > 5_000_000) {
                throw new IllegalArgumentException();
            }
            var node = json.readTree(body);
            if (node == null || !node.isObject()) {
                throw new IllegalArgumentException();
            }
            return node;
        } catch (RuntimeException invalid) {
            throw new IotLabException("RESPONSE_JSON_INVALID");
        }
    }

    public Page fetchObservations(List<Long> streamIds, Instant from, Instant to, int top, int skip) {
        properties.validateForUse();
        if (streamIds == null || streamIds.isEmpty() || streamIds.stream().anyMatch(id -> id == null || id <= 0)
                || from == null || to == null || from.isAfter(to) || top < 1 || top > 90 || skip < 0) {
            throw new IotLabException("REQUEST_ARGUMENT_INVALID");
        }
        var window = new IotLabTimeWindow(from, to);
        URI uri = URI.create(base() + "/observations/dataStreamIds/byRange?startTime="
                + encode(IotLabTimeWindow.format(window.from())) + "&endTime="
                + encode(IotLabTimeWindow.format(window.to())) + "&top=" + top + "&skip=" + skip + "&count=true");
        var response = authorized(uri, json.writeValueAsString(streamIds));
        if (response.statusCode() != 200) {
            throw new IotLabException("OBSERVATIONS_HTTP_FAILURE");
        }
        var payload = parseJson(response.body());
        var count = payload.get("count");
        var values = payload.get("value");
        if (count == null || !count.isIntegralNumber() || count.asLong() < 0 || values == null || !values.isArray()
                || values.size() > top) {
            throw new IotLabException("OBSERVATIONS_RESPONSE_INVALID");
        }
        List<Observation> rows = new ArrayList<>();
        for (var row : values) {
            if (!row.isObject()) {
                throw new IotLabException("OBSERVATIONS_ROW_INVALID");
            }
            rows.add(new Observation(field(row, "dataStreamId"), field(row, "id"), field(row, "result"),
                    field(row, "resultTime")));
        }
        return new Page(count.asLong(), List.copyOf(rows),
                new RequestMetadata(List.copyOf(streamIds), window.from(), window.to(), top, skip, 200));
    }

    private static String field(JsonNode node, String name) {
        var value = node.get(name);
        return value != null && value.isString() ? value.asString() : null;
    }

    private String base() {
        return properties.getApiUrl().replaceAll("/+$", "");
    }

    /**
     * Shape verified against station22-sample.json; absent metadata is a controlled limitation.
     */
    public List<StationStream> fetchStation(long stationId) {
        properties.validateForUse();
        var response = authorized(URI.create(base() + "/stations/" + stationId), null);
        if (response.statusCode() == 404) {
            throw new IotLabException("STATION_NOT_FOUND");
        }
        if (response.statusCode() != 200) {
            throw new IotLabException("STATION_HTTP_FAILURE");
        }
        var root = parseJson(response.body());
        var streams = root.get("multiDataStreamDTOs");
        if (!root.path("stationId").isIntegralNumber() || root.path("stationId").asLong() != stationId
                || streams == null || !streams.isArray()) {
            throw new IotLabException("STATION_STRUCTURE_UNVERIFIED");
        }
        List<StationStream> result = new ArrayList<>();
        Set<Long> ids = new HashSet<>();
        for (var stream : streams) {
            var id = stream.path("multiDataStreamId");
            var sensor = stream.path("sensor").path("sensorId");
            if (!id.isIntegralNumber() || !sensor.isIntegralNumber() || !ids.add(id.asLong())) {
                throw new IotLabException("STATION_STRUCTURE_UNVERIFIED");
            }
            result.add(new StationStream(id.asLong(), sensor.asLong()));
        }
        return List.copyOf(result);
    }
}
