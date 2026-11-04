package ctu.project.DuriCare.agent.tool;

import java.util.Map;

import ctu.project.DuriCare.auth.CurrentUserContext;
import ctu.project.DuriCare.device.service.ISoilProfileService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.*;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class SoilProfileTool {
    private final CurrentUserContext users;
    private final ISoilProfileService profiles;

    @Tool(name = "getSoilProfile", description = "Read latest soil pH, EC, N, P, K with recordedAt, raw unit/source/status and Java-computed seven-day min/max/mean and point counts for the exact zone. Use for nutrient, pH, EC and fertilizer questions. Use getSensorData for temperature, air humidity and soil moisture. NO_TARGET means no agronomic bands exist; never interpret values or recommend fertilizer without relevant searchKnowledge evidence. NONE means unitless, exposed as null unit. Missing data is not zero.")
    public Object getSoilProfile(@ToolParam(description = "Exact zone code") String zoneCode) {
        if (!users.allowToolZone("getSoilProfile", zoneCode)) return Map.of("error", CurrentUserContext.TOOL_REFUSAL);
        log.info("AI tool invoked: getSoilProfile(zoneCode={})", zoneCode);
        return profiles.getSoilProfile(zoneCode);
    }
}
