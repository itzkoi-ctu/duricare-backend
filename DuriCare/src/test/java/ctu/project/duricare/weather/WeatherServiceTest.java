package ctu.project.duricare.weather;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.weather.dto.WeatherResponse;
import ctu.project.duricare.weather.service.WeatherService;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WeatherServiceTest {
    private final RestTemplate restTemplate = mock(RestTemplate.class);
    private MutableClock clock;
    private WeatherService weatherService;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-09-29T00:00:00Z"));
        weatherService = new WeatherService(restTemplate, Duration.ofMinutes(10), clock);
    }

    @Test
    void getForFarm_nullFarmOrMissingCoordinates_returnsNullWithoutCallingApi() {
        assertNull(weatherService.getForFarm(null));

        Farm farmNoCoords = Farm.builder().id(1L).name("No coords").build();
        assertNull(weatherService.getForFarm(farmNoCoords));

        Farm farmOnlyLat = Farm.builder().id(2L).latitude(10.5).build();
        assertNull(weatherService.getForFarm(farmOnlyLat));

        Farm farmOnlyLon = Farm.builder().id(3L).longitude(105.8).build();
        assertNull(weatherService.getForFarm(farmOnlyLon));

        verifyNoInteractions(restTemplate);
    }

    @Test
    void getForFarm_successfulApiCall_parsesAllFieldsAndCachesFor10Minutes() {
        Farm farm = Farm.builder().id(1L).latitude(10.25).longitude(105.75).name("Farm Cai Mon").build();

        Map<String, Object> mockResponse = Map.of("current",
                Map.of("temperature_2m", 29.4, "relative_humidity_2m", 82.0, "weather_code", 2), "daily",
                Map.of("precipitation_probability_max", List.of(65, 30), "precipitation_sum", List.of(12.5, 4.3)));

        when(restTemplate.getForObject(anyString(), eq(Map.class))).thenReturn(mockResponse);

        // 1st call: cache miss -> calls API
        WeatherResponse response1 = weatherService.getForFarm(farm);
        assertNotNull(response1);
        assertEquals(29.4, response1.temperature());
        assertEquals(82.0, response1.humidity());
        assertEquals(2, response1.weatherCode());
        assertEquals(65, response1.precipitationProbabilityToday());
        assertEquals(16.8, response1.expectedRainMm48h());
        assertEquals(Instant.parse("2026-09-29T00:00:00Z"), response1.fetchedAt());
        assertEquals("Open-Meteo", response1.source());

        verify(restTemplate, times(1)).getForObject(contains("latitude=10.25&longitude=105.75"), eq(Map.class));

        // 2nd call at 5 minutes: cache hit -> no additional API call
        clock.advance(Duration.ofMinutes(5));
        WeatherResponse response2 = weatherService.getForFarm(farm);
        assertSame(response1, response2);
        verify(restTemplate, times(1)).getForObject(anyString(), eq(Map.class));

        // 3rd call at 11 minutes: cache expired -> calls API again
        clock.advance(Duration.ofMinutes(6)); // total 11 min
        WeatherResponse response3 = weatherService.getForFarm(farm);
        assertNotNull(response3);
        assertEquals(Instant.parse("2026-09-29T00:11:00Z"), response3.fetchedAt());
        verify(restTemplate, times(2)).getForObject(anyString(), eq(Map.class));
    }

    @Test
    void getForFarm_apiFailsWithNoPriorCache_returnsNullAndNeverThrows() {
        Farm farm = Farm.builder().id(1L).latitude(10.25).longitude(105.75).build();
        when(restTemplate.getForObject(anyString(), eq(Map.class)))
                .thenThrow(new RestClientException("Connection timeout"));

        WeatherResponse response = assertDoesNotThrow(() -> weatherService.getForFarm(farm));
        assertNull(response);
    }

    @Test
    void getForFarm_apiFailsAfterCacheExpired_returnsLastCachedValueAndNeverThrows() {
        Farm farm = Farm.builder().id(1L).latitude(10.25).longitude(105.75).build();

        Map<String, Object> mockResponse = Map.of("current",
                Map.of("temperature_2m", 28.0, "relative_humidity_2m", 80.0, "weather_code", 1), "daily",
                Map.of("precipitation_probability_max", List.of(20), "precipitation_sum", List.of(0.0)));

        when(restTemplate.getForObject(anyString(), eq(Map.class))).thenReturn(mockResponse) // 1st call succeeds
                .thenThrow(new RestClientException("503 Service Unavailable")); // subsequent calls fail

        WeatherResponse initial = weatherService.getForFarm(farm);
        assertNotNull(initial);
        assertEquals(28.0, initial.temperature());

        // Advance beyond 10 minutes TTL
        clock.advance(Duration.ofMinutes(15));

        // Call fails, but should fall back to last cached value
        WeatherResponse fallback = assertDoesNotThrow(() -> weatherService.getForFarm(farm));
        assertNotNull(fallback);
        assertEquals(28.0, fallback.temperature());
        assertEquals(initial.fetchedAt(), fallback.fetchedAt());
    }

    private static class MutableClock extends Clock {
        private Instant instant;

        public MutableClock(Instant instant) {
            this.instant = instant;
        }

        public void advance(Duration duration) {
            this.instant = this.instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
