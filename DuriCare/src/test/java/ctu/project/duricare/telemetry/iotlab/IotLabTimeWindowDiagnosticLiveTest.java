package ctu.project.duricare.telemetry.iotlab;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatterBuilder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.telemetry.iotlab.client.IotLabClient;
import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Read-only, explicit opt-in probe. Reuses the production authentication unchanged.
 */
@EnabledIfEnvironmentVariable(named = "IOTLAB_LIVE_TEST", matches = "true")
class IotLabTimeWindowDiagnosticLiveTest {
    record Result(String variant, String startTime, String endTime, int httpStatus, long count, int fetched,
            Instant minResultTime, Instant maxResultTime, List<String> ids) {
    }

    @Test
    void comparesBatchAndSingleStreamResponseShapeWithoutChangingParser() throws Exception {
        var p = new IotLabProperties();
        p.setEnabled(true);
        p.setAuthUrl(required("IOTLAB_AUTH_URL"));
        p.setApiUrl(required("IOTLAB_API_URL"));
        p.setUsername(required("IOTLAB_USERNAME"));
        p.setPassword(required("IOTLAB_PASSWORD"));
        p.setClientId(System.getenv().getOrDefault("IOTLAB_CLIENT_ID", "iotlab"));
        var client = IotLabTestSupport.client(p, Clock.systemUTC());
        Instant from = Instant.parse("2026-10-12T15:42:00.678Z"), to = Instant.parse("2026-10-13T15:42:02.799Z");
        var evidence = new ArrayList<Map<String, Object>>();
        for (var streams : List.of(List.of(95L, 104L, 105L), List.of(95L), List.of(104L), List.of(105L))) {
            var page = client.fetchObservations(streams, from, to, 90, 0);
            var summary = new LinkedHashMap<String, Object>();
            summary.put("streamIds", streams);
            summary.put("startTime", format(from, 3));
            summary.put("endTime", format(to, 3));
            summary.put("count", page.count());
            summary.put("sampleRows", page.rows().size());
            summary.put("sampleNullId", page.rows().stream().filter(r -> r.id() == null).count());
            summary.put("sampleNullResult", page.rows().stream().filter(r -> r.result() == null).count());
            summary.put("sampleNullTime", page.rows().stream().filter(r -> r.resultTime() == null).count());
            evidence.add(summary);
        }
        String output = JsonMapper.builder().build().writerWithDefaultPrettyPrinter().writeValueAsString(evidence);
        Path directory = Path.of("verification", "iotlab-phase1a2");
        Files.createDirectories(directory);
        Files.writeString(directory.resolve("batch-shape-diagnostic.json"), output);
        System.out.println("IOTLAB_BATCH_SHAPE_DIAGNOSTIC\n" + output);
    }

    @Test
    void comparesFractionPrecisionAndMillisecondShiftControls() throws Exception {
        var p = new IotLabProperties();
        p.setEnabled(true);
        p.setAuthUrl(required("IOTLAB_AUTH_URL"));
        p.setApiUrl(required("IOTLAB_API_URL"));
        p.setUsername(required("IOTLAB_USERNAME"));
        p.setPassword(required("IOTLAB_PASSWORD"));
        p.setClientId(System.getenv().getOrDefault("IOTLAB_CLIENT_ID", "iotlab"));
        var client = IotLabTestSupport.client(p, Clock.systemUTC());
        var from = Instant.parse(System.getenv().getOrDefault("IOTLAB_DIAGNOSTIC_FROM", "2026-10-11T09:24:27.595Z"));
        var to = Instant.parse(System.getenv().getOrDefault("IOTLAB_DIAGNOSTIC_TO", "2026-10-12T09:24:27.595Z"));
        long stream = Long.parseLong(System.getenv().getOrDefault("IOTLAB_DIAGNOSTIC_STREAM", "104"));
        assertTrue(from.isBefore(to));
        assertEquals(0, from.getNano() % 1_000_000,
                "Use millisecond-aligned input for equivalent 3/6/9 digit variants");
        assertEquals(0, to.getNano() % 1_000_000);
        var results = new ArrayList<Result>();
        for (int digits : new int[]{0, 3, 6, 9}) {
            results.add(fetch(client, p, stream, "fraction-" + digits, format(from, digits), format(to, digits)));
        }
        for (int digits : new int[]{6, 9}) {
            results.add(fetch(client, p, stream, "millisecond-shift-control-" + digits,
                    format(millisecondInterpretation(from, digits), 3),
                    format(millisecondInterpretation(to, digits), 3)));
        }
        var json = JsonMapper.builder().build();
        var evidence = new LinkedHashMap<String, Object>();
        evidence.put("executedAt", Instant.now().toString());
        evidence.put("streamId", stream);
        evidence.put("note",
                "0 digits truncates subsecond precision; 3/6/9 represent exactly the same instants. Min/max cover every fetched page.");
        var summaries = results.stream().map(r -> {
            var m = new LinkedHashMap<String, Object>();
            m.put("variant", r.variant());
            m.put("startTime", r.startTime());
            m.put("endTime", r.endTime());
            m.put("httpStatus", r.httpStatus());
            m.put("count", r.count());
            m.put("fetched", r.fetched());
            m.put("minResultTime", Objects.toString(r.minResultTime(), null));
            m.put("maxResultTime", Objects.toString(r.maxResultTime(), null));
            return m;
        }).toList();
        evidence.put("results", summaries);
        boolean sixMatches = results.get(2).httpStatus() == 200 && results.get(4).httpStatus() == 200
                && results.get(2).ids().equals(results.get(4).ids());
        boolean nineMatches = results.get(3).httpStatus() == 200 && results.get(5).httpStatus() == 200
                && results.get(3).ids().equals(results.get(5).ids());
        boolean differs = !results.get(1).ids().equals(results.get(2).ids())
                || !results.get(1).ids().equals(results.get(3).ids());
        evidence.put("sixDigitMatchesShiftControl", sixMatches);
        evidence.put("nineDigitMatchesShiftControl", nineMatches);
        evidence.put("canonicalDiffersFromHigherPrecision", differs);
        evidence.put("hypothesisConfirmed", sixMatches && nineMatches && differs && results.get(1).count() > 0);
        String output = json.writerWithDefaultPrettyPrinter().writeValueAsString(evidence);
        Path directory = Path.of("verification", "iotlab-phase1a2");
        Files.createDirectories(directory);
        Files.writeString(directory.resolve("time-window-diagnostic.json"), output);
        System.out.println("IOTLAB_TIME_WINDOW_DIAGNOSTIC\n" + output);
    }

    private static Instant millisecondInterpretation(Instant instant, int digits) {
        long fraction = instant.getNano() / (digits == 6 ? 1000 : 1);
        return Instant.ofEpochSecond(instant.getEpochSecond()).plusMillis(fraction);
    }

    private static String format(Instant instant, int digits) {
        return new DateTimeFormatterBuilder().appendInstant(digits).toFormatter().format(instant);
    }

    private static String required(String key) {
        String value = System.getenv(key);
        assertNotNull(value, "Missing environment variable: " + key);
        assertFalse(value.isBlank(), "Empty environment variable: " + key);
        return value;
    }

    @SuppressWarnings("unchecked")
    private static Result fetch(IotLabClient client, IotLabProperties p, long stream, String variant, String from,
            String to) throws Exception {
        var method = IotLabClient.class.getDeclaredMethod("authorized", URI.class, String.class);
        method.setAccessible(true);
        var json = JsonMapper.builder().build();
        long count = -1;
        var ids = new TreeSet<String>();
        int fetched = 0;
        Instant min = null, max = null;
        for (int page = 0; page < 100; page++) {
            URI uri = URI.create(p.getApiUrl().replaceAll("/+$", "") + "/observations/dataStreamIds/byRange?startTime="
                    + URLEncoder.encode(from, StandardCharsets.UTF_8) + "&endTime="
                    + URLEncoder.encode(to, StandardCharsets.UTF_8) + "&top=90&skip=" + page * 90 + "&count=true");
            var response = (HttpResponse<String>) method.invoke(client, uri, "[" + stream + "]");
            if (response.statusCode() != 200) {
                return new Result(variant, from, to, response.statusCode(), -1, fetched, min, max, List.copyOf(ids));
            }
            var payload = json.readTree(response.body());
            assertTrue(payload.path("count").isIntegralNumber());
            var rows = payload.path("value");
            assertTrue(rows.isArray());
            if (count < 0) {
                count = payload.path("count").asLong();
            }
            assertEquals(count, payload.path("count").asLong(), "Changing count; rerun with a historical window");
            for (var row : rows) {
                var time = ZonedDateTime.parse(row.path("resultTime").asString()).toInstant();
                min = min == null || time.isBefore(min) ? time : min;
                max = max == null || time.isAfter(max) ? time : max;
                ids.add(row.path("id").asString());
                fetched++;
            }
            if (fetched >= count || rows.size() < 90) {
                break;
            }
        }
        assertEquals(count, fetched, "Incomplete diagnostic pagination for " + variant);
        return new Result(variant, from, to, 200, count, fetched, min, max, List.copyOf(ids));
    }
}
