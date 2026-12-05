package ctu.project.duricare.assistant.tool;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import ctu.project.duricare.assistant.dto.WeatherSnapshot;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.weather.dto.WeatherResponse;
import ctu.project.duricare.weather.service.WeatherService;

@Component
@RequiredArgsConstructor
@Slf4j
public class WeatherTool {
    private final ZoneRepository zoneRepository;
    private final WeatherService weatherService;
    private final CurrentUserContext currentUser;

    @Tool(name = "getWeather", description = "LEGACY_CALENDAR_2D: Get current model weather and a two-calendar-day precipitation sum for the "
            + "location of one specific DuriCare zone. Use this tool when reasoning about "
            + "current model conditions. The amount is not rolling next48h or historical measured rain; use getWeatherEvidence for exact windows when available. Use when the user asks about current weather "
            + "conditions or rain forecast for a specific zone. The zoneCode must identify "
            + "the requested zone, for example ZONE-01. Do not use this tool for historical "
            + "sensor data, care logs, or general gardening advice without a specific zone.")
    public WeatherSnapshot getWeather(
            @ToolParam(description = "The exact DuriCare zone code, for example ZONE-01") String zoneCode) {
        if (!currentUser.allowToolZone("getWeather", zoneCode)) {
            return new WeatherSnapshot(null, null, null, zoneCode, CurrentUserContext.TOOL_REFUSAL);
        }
        log.info("AI tool invoked: getWeather(zoneCode={})", zoneCode);

        Zone zone = zoneRepository.findByCode(zoneCode).orElse(null);
        if (zone == null) {
            log.warn("Cannot get weather: zone not found: {}", zoneCode);
            return emptySnapshot(zoneCode);
        }

        Farm farm = zone.getFarm();
        WeatherResponse weather = weatherService.getForFarm(farm);
        if (weather == null) {
            log.warn("Cannot get weather: no weather data available for zone {}", zoneCode);
            return emptySnapshot(zoneCode);
        }

        Double totalRainfallMm = weather.expectedRainMm48h();
        Boolean rainExpectedNext48h = totalRainfallMm == null ? null : totalRainfallMm > 0;

        return new WeatherSnapshot(weather.temperature(), rainExpectedNext48h, totalRainfallMm, zoneCode);
    }

    private WeatherSnapshot emptySnapshot(String zoneCode) {
        return new WeatherSnapshot(null, null, null, zoneCode);
    }
}
