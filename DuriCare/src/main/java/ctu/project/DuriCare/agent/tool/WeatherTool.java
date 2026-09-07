package ctu.project.DuriCare.agent.tool;

import java.util.List;
import java.util.Map;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import ctu.project.DuriCare.device.entity.Farm;
import ctu.project.DuriCare.device.entity.Zone;
import ctu.project.DuriCare.device.repository.ZoneRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@RequiredArgsConstructor
@Slf4j
public class WeatherTool {
    private final ZoneRepository zoneRepository;
    private final RestTemplate restTemplate = new RestTemplate();

    @Tool(
            name = "getWeather",
            description = "Get the current weather and next 48-hour rainfall forecast for the "
                    + "location of one specific DuriCare zone. Use this tool when reasoning about "
                    + "whether irrigation is needed, or when the user asks about current weather "
                    + "conditions or rain forecast for a specific zone. The zoneCode must identify "
                    + "the requested zone, for example ZONE-01. Do not use this tool for historical "
                    + "sensor data, care logs, or general gardening advice without a specific zone.")
    public WeatherSnapshot getWeather(
            @ToolParam(description = "The exact DuriCare zone code, for example ZONE-01") String zoneCode) {
        log.info("AI tool invoked: getWeather(zoneCode={})", zoneCode);

        Zone zone = zoneRepository.findByCode(zoneCode).orElse(null);
        if (zone == null) {
            log.warn("Cannot get weather: zone not found: {}", zoneCode);
            return emptySnapshot(zoneCode);
        }

        Farm farm = zone.getFarm();
        if (farm == null || farm.getLatitude() == null || farm.getLongitude() == null) {
            log.warn("Cannot get weather: coordinates are not configured for zone {}", zoneCode);
            return emptySnapshot(zoneCode);
        }

        String url = "https://api.open-meteo.com/v1/forecast"
                + "?latitude=" + farm.getLatitude()
                + "&longitude=" + farm.getLongitude()
                + "&current=temperature_2m,precipitation"
                + "&daily=precipitation_sum"
                + "&forecast_days=2"
                + "&timezone=auto";

        try {
            Map<?, ?> response = restTemplate.getForObject(url, Map.class);
            return toSnapshot(zoneCode, response);
        } catch (Exception exception) {
            log.warn("Cannot get weather from Open-Meteo for zone {}", zoneCode, exception);
            return emptySnapshot(zoneCode);
        }
    }

    private WeatherSnapshot toSnapshot(String zoneCode, Map<?, ?> response) {
        if (response == null) {
            return emptySnapshot(zoneCode);
        }

        Map<?, ?> current = asMap(response.get("current"));
        Map<?, ?> daily = asMap(response.get("daily"));
        Double currentTemperature = asDouble(current.get("temperature_2m"));
        Double totalRainfallMm = sumNextTwoDays(daily.get("precipitation_sum"));
        Boolean rainExpectedNext48h = totalRainfallMm == null ? null : totalRainfallMm > 0;

        return new WeatherSnapshot(currentTemperature, rainExpectedNext48h, totalRainfallMm, zoneCode);
    }

    private Double sumNextTwoDays(Object precipitationValues) {
        if (!(precipitationValues instanceof List<?> values)) {
            return null;
        }

        double total = 0;
        int days = Math.min(values.size(), 2);
        for (int index = 0; index < days; index++) {
            Double value = asDouble(values.get(index));
            if (value == null) {
                return null;
            }
            total += value;
        }
        return total;
    }

    private Map<?, ?> asMap(Object value) {
        return value instanceof Map<?, ?> map ? map : Map.of();
    }

    private Double asDouble(Object value) {
        return value instanceof Number number ? number.doubleValue() : null;
    }

    private WeatherSnapshot emptySnapshot(String zoneCode) {
        return new WeatherSnapshot(null, null, null, zoneCode);
    }
}
