package ctu.project.duricare.weather;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionTimedOutException;

import ctu.project.duricare.weather.client.WeatherHttpClient;
import ctu.project.duricare.weather.config.WeatherSettings;
import ctu.project.duricare.weather.repository.WeatherJobRepository;
import ctu.project.duricare.weather.worker.WeatherWorker;

import static ctu.project.duricare.weather.dto.WeatherTypes.Dataset;
import static ctu.project.duricare.weather.dto.WeatherTypes.Location;
import static ctu.project.duricare.weather.dto.WeatherTypes.Window;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyBoolean;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.anyList;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WeatherWriteFailureTest {
    @Test
    void transactionTimeoutRetainsLeaseRecoveryWithoutFalseInvalidPayload() {
        var jobs = mock(WeatherJobRepository.class);
        var from = Instant.parse("2026-11-01T00:00:00Z");
        var now = Instant.parse("2026-11-15T00:00:00Z");
        var location = new Location(UUID.randomUUID(), 4, 1, 10, 105, true);
        var lease = new WeatherJobRepository.Lease(UUID.randomUUID(), 1, UUID.randomUUID(), 1, 1, 0, 1,
                UUID.randomUUID(), location, Dataset.OPEN_METEO_ERA5_V1, "BACKFILL",
                new Window(from, from.plusSeconds(86400)));
        when(jobs.claim(false, true)).thenReturn(lease);
        byte[] body;
        try {
            body = Files.readAllBytes(Path.of("docs/weather-001/c0-v2/fixtures/era5-one-day.json"));
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        final byte[] valid = body;
        var client = new WeatherHttpClient(Clock.fixed(now, ZoneOffset.UTC)) {
            @Override
            public Response fetch(Dataset d, Location l, Window w) {
                return new Response(valid, now, now.plusMillis(1));
            }
        };
        when(jobs.complete(eq(lease), anyList(), anyInt())).thenThrow(new TransactionTimedOutException("TEST_ONLY"));
        try (var worker = new WeatherWorker(new WeatherSettings(true, false, true, false), jobs, client,
                Clock.fixed(now, ZoneOffset.UTC))) {
            assertTrue(worker.processOne());
        }
        verify(jobs).complete(eq(lease), anyList(), anyInt());
        verify(jobs, never()).failed(any(), anyString(), anyBoolean(), any());
    }
}
