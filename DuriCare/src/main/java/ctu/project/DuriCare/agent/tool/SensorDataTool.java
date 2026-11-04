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
@Slf4j
public class SensorDataTool {
    private final SensorReadingQueryService sensorReadingQueryService;
    private final ctu.project.DuriCare.auth.CurrentUserContext currentUser;
    private final ctu.project.DuriCare.device.source.SourceReadingQueryService evidence;

    public SensorDataTool(SensorReadingQueryService service, ctu.project.DuriCare.auth.CurrentUserContext users) {
        this(service, users, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public SensorDataTool(SensorReadingQueryService service, ctu.project.DuriCare.auth.CurrentUserContext users, ctu.project.DuriCare.device.source.SourceReadingQueryService evidence) {
        this.sensorReadingQueryService = service;
        this.currentUser = users;
        this.evidence = evidence;
    }

    @Tool(
            name = "getSensorData",
            description = "Get the current/latest sensor readings for one specific DuriCare zone. "
                    + "Use this tool when the user asks about current garden conditions, "
                    + "including the latest temperature, air humidity, or soil moisture. "
                    + "The zoneCode must identify the requested zone, for example ZONE-01. "
                    + "Do not use this tool for historical readings, care logs, weather, "
                    + "general gardening advice, or questions without a specific zone, use Vietnam Timezone not UTC.")
    @org.springframework.transaction.annotation.Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public SensorSnapshot getSensorData(
            @ToolParam(description = "The exact DuriCare zone code, for example ZONE-01") String zoneCode) {
        if (!currentUser.allowToolZone("getSensorData", zoneCode)) {
            return new SensorSnapshot(null, null, null, zoneCode, ctu.project.DuriCare.auth.CurrentUserContext.TOOL_REFUSAL);
        }
        log.info("AI tool invoked: getSensorData(zoneCode={})", zoneCode);

        var temperature = latestReading(zoneCode, SensorType.TEMPERATURE);
        var humidity = latestReading(zoneCode, SensorType.HUMIDITY);
        var soilMoisture = latestReading(zoneCode, SensorType.SOIL_MOISTURE);

        return new SensorSnapshot(temperature == null ? null : temperature.value(), humidity == null ? null : humidity.value(),
                soilMoisture == null ? null : soilMoisture.value(), zoneCode, null,
                temperature == null ? null : temperature.recordAt(), humidity == null ? null : humidity.recordAt(),
                soilMoisture == null ? null : soilMoisture.recordAt(),
                evidence(temperature, zoneCode), evidence(humidity, zoneCode), evidence(soilMoisture, zoneCode));
    }

    private ctu.project.DuriCare.device.source.SourceReadingEvidence evidence(SensorReadingResponse r, String zone) {
        return evidence == null || r == null ? null : evidence.evidence(zone, r.id());
    }

    private SensorReadingResponse latestReading(String zoneCode, SensorType type) {
        try {
            return sensorReadingQueryService.getLatest(zoneCode, type);
        } catch (ResourceNotFoundException exception) {
            log.warn("No latest {} reading available for zone {}", type, zoneCode);
            return null;
        }
    }
}
