package ctu.project.DuriCare.agent.tool;

import ctu.project.DuriCare.device.dto.SensorReadingResponse;
import ctu.project.DuriCare.device.enums.SensorType;
import ctu.project.DuriCare.device.exception.ResourceNotFoundException;
import ctu.project.DuriCare.device.service.SensorReadingQueryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class SensorDataTool {
    private final SensorReadingQueryService sensorReadingQueryService;
    private final ctu.project.DuriCare.auth.CurrentUserContext currentUser;

    @Tool(
            name = "getSensorData",
            description = "Get the current/latest sensor readings for one specific DuriCare zone. "
                    + "Use this tool when the user asks about current garden conditions, "
                    + "including the latest temperature, air humidity, or soil moisture. "
                    + "The zoneCode must identify the requested zone, for example ZONE-01. "
                    + "Do not use this tool for historical readings, care logs, weather, "
                    + "general gardening advice, or questions without a specific zone, use Vietnam Timezone not UTC.")
    public SensorSnapshot getSensorData(
            @ToolParam(description = "The exact DuriCare zone code, for example ZONE-01") String zoneCode) {
        if (!currentUser.allowToolZone("getSensorData", zoneCode)) {
            return new SensorSnapshot(null, null, null, zoneCode, ctu.project.DuriCare.auth.CurrentUserContext.TOOL_REFUSAL);
        }
        log.info("AI tool invoked: getSensorData(zoneCode={})", zoneCode);

        Double temperature = latestValue(zoneCode, SensorType.TEMPERATURE);
        Double humidity = latestValue(zoneCode, SensorType.HUMIDITY);
        Double soilMoisture = latestValue(zoneCode, SensorType.SOIL_MOISTURE);

        return new SensorSnapshot(temperature, humidity, soilMoisture, zoneCode);
    }

    private Double latestValue(String zoneCode, SensorType type) {
        try {
            SensorReadingResponse reading = sensorReadingQueryService.getLatest(zoneCode, type);
            return reading.value();
        } catch (ResourceNotFoundException exception) {
            log.warn("No latest {} reading available for zone {}", type, zoneCode);
            return null;
        }
    }
}
