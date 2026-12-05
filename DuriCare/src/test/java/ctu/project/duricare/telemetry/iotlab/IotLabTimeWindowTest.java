package ctu.project.duricare.telemetry.iotlab;

import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import ctu.project.duricare.telemetry.iotlab.dto.IotLabTimeWindow;

import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.Server;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.client;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.properties;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.respond;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.from;

class IotLabTimeWindowTest {
    @ParameterizedTest
    @ValueSource(strings = {"2026-10-12T09:24:27Z", "2026-10-12T09:24:27.595Z", "2026-10-12T09:24:27.595291Z",
            "2026-10-12T09:24:27.902041400Z"})
    void formatterEmitsExactlyThreeDigitsForZeroThreeSixAndNineFractionalDigits(String input) {
        assertThat(IotLabTimeWindow.format(Instant.parse(input))).matches("2026-10-12T09:24:27\\.[0-9]{3}Z");
    }

    @Test
    void boundsFloorStartAndCeilEndIncludingSecondRolloverAndAlignedInstants() {
        var window = new IotLabTimeWindow(Instant.parse("2026-10-12T09:24:27.595291Z"),
                Instant.parse("2026-10-12T09:24:27.999999999Z"));
        assertThat(window.from()).isEqualTo(Instant.parse("2026-10-12T09:24:27.595Z"));
        assertThat(window.to()).isEqualTo(Instant.parse("2026-10-12T09:24:28Z"));
        assertThat(IotLabTimeWindow.ceil(window.from())).isEqualTo(window.from());
        assertThat(window.contains(window.from())).isTrue();
        assertThat(window.contains(window.to())).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"595291", "902041400"})
    void mockServerReadingFractionsAsMillisecondsRejectsOldWindowAndAcceptsNewFormat(String fraction) throws Exception {
        try (var server = new Server()) {
            server.route("/token", e -> respond(e, 200, "{\"access_token\":\"TEST-token\",\"expires_in\":1800}"));
            Instant sample = Instant.parse("2026-10-12T09:25:00Z");
            server.route("/observations/dataStreamIds/byRange", e -> {
                var query = new HashMap<String, String>();
                for (String part : e.getRequestURI().getRawQuery().split("&")) {
                    var pair = part.split("=", 2);
                    query.put(pair[0], URLDecoder.decode(pair[1], StandardCharsets.UTF_8));
                }
                var from = buggyParse(query.get("startTime"));
                var to = buggyParse(query.get("endTime"));
                boolean inside = !sample.isBefore(from) && !sample.isAfter(to);
                respond(e, 200, inside
                        ? "{\"count\":1,\"value\":[{\"dataStreamId\":\"104\",\"id\":\"TEST-1\",\"result\":\"25 °C\",\"resultTime\":\"2026-10-12T09:25:00Z[UTC]\"}]}"
                        : "{\"count\":0,\"value\":[]}");
            });
            Instant from = Instant.parse("2026-10-12T09:24:27." + fraction + "Z"), to = from.plusSeconds(60);
            var http = HttpClient.newHttpClient();
            var oldUri = URI
                    .create(server.base() + "/observations/dataStreamIds/byRange?startTime=" + from + "&endTime=" + to);
            var old = http.send(
                    HttpRequest.newBuilder(oldUri).POST(HttpRequest.BodyPublishers.ofString("[104]")).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertThat(old.body()).contains("\"count\":0");
            var fixed = client(properties(server.base()), Clock.systemUTC()).fetchObservations(List.of(104L), from, to,
                    90, 0);
            assertThat(fixed.count()).isEqualTo(1);
            assertThat(new IotLabTimeWindow(fixed.request().from(), fixed.request().to()).contains(sample)).isTrue();
        }
    }

    private static Instant buggyParse(String value) {
        int dot = value.indexOf('.');
        return Instant.parse(value.substring(0, dot) + "Z")
                .plusMillis(Long.parseLong(value.substring(dot + 1, value.length() - 1)));
    }
}
