package ctu.project.duricare.assistant.tool;

import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ctu.project.duricare.assistant.dto.WeatherSnapshot;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.AuthTestSupport;
import ctu.project.duricare.weather.dto.WeatherResponse;
import ctu.project.duricare.weather.service.WeatherService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WeatherToolTest {
    private final ZoneRepository zoneRepository = mock(ZoneRepository.class);
    private final WeatherService weatherService = mock(WeatherService.class);
    private WeatherTool weatherTool;

    @BeforeEach
    void setUp() {
        weatherTool = new WeatherTool(zoneRepository, weatherService, AuthTestSupport.adminContext());
    }

    @Test
    void getWeather_validZone_delegatesToWeatherService() {
        Farm farm = Farm.builder().id(1L).latitude(10.5).longitude(105.8).build();
        Zone zone = Zone.builder().id(10L).code("ZONE-01").farm(farm).build();

        when(zoneRepository.findByCode("ZONE-01")).thenReturn(Optional.of(zone));
        when(weatherService.getForFarm(farm)).thenReturn(new WeatherResponse(31.2, 75.0, 1, 40, 15.0, Instant.now()));

        WeatherSnapshot snapshot = weatherTool.getWeather("ZONE-01");

        assertNotNull(snapshot);
        assertEquals(31.2, snapshot.currentTemperature());
        assertTrue(snapshot.rainExpectedNext48h());
        assertEquals(15.0, snapshot.totalRainfallMm());
        assertEquals("ZONE-01", snapshot.zoneCode());
    }

    @Test
    void getWeather_zeroRainfall_setsRainExpectedToFalse() {
        Farm farm = Farm.builder().id(1L).latitude(10.5).longitude(105.8).build();
        Zone zone = Zone.builder().id(10L).code("ZONE-01").farm(farm).build();

        when(zoneRepository.findByCode("ZONE-01")).thenReturn(Optional.of(zone));
        when(weatherService.getForFarm(farm)).thenReturn(new WeatherResponse(30.0, 70.0, 0, 0, 0.0, Instant.now()));

        WeatherSnapshot snapshot = weatherTool.getWeather("ZONE-01");

        assertNotNull(snapshot);
        assertEquals(30.0, snapshot.currentTemperature());
        assertFalse(snapshot.rainExpectedNext48h());
        assertEquals(0.0, snapshot.totalRainfallMm());
        assertEquals("ZONE-01", snapshot.zoneCode());
    }

    @Test
    void getWeather_zoneNotFound_returnsEmptySnapshot() {
        when(zoneRepository.findByCode("UNKNOWN")).thenReturn(Optional.empty());

        WeatherSnapshot snapshot = weatherTool.getWeather("UNKNOWN");

        assertNotNull(snapshot);
        assertNull(snapshot.currentTemperature());
        assertNull(snapshot.rainExpectedNext48h());
        assertNull(snapshot.totalRainfallMm());
        assertEquals("UNKNOWN", snapshot.zoneCode());
        verifyNoInteractions(weatherService);
    }

    @Test
    void getWeather_weatherServiceReturnsNull_returnsEmptySnapshot() {
        Farm farm = Farm.builder().id(1L).build();
        Zone zone = Zone.builder().id(10L).code("ZONE-01").farm(farm).build();

        when(zoneRepository.findByCode("ZONE-01")).thenReturn(Optional.of(zone));
        when(weatherService.getForFarm(farm)).thenReturn(null);

        WeatherSnapshot snapshot = weatherTool.getWeather("ZONE-01");

        assertNotNull(snapshot);
        assertNull(snapshot.currentTemperature());
        assertNull(snapshot.rainExpectedNext48h());
        assertNull(snapshot.totalRainfallMm());
        assertEquals("ZONE-01", snapshot.zoneCode());
    }
}
