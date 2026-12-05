package ctu.project.duricare.assistant.tool;

import java.util.Map;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.telemetry.analytics.service.IMoistureTrendService;

@Component
@RequiredArgsConstructor
@Slf4j
public class MoistureTrendTool {
    private final CurrentUserContext users;
    private final IMoistureTrendService trends;

    @Tool(name = "getMoistureTrend", description = "Compute deterministic soil drying trend for 'when will this zone need watering' questions. Quote ONLY returned slopePerHour, hoursToLower and projectedAt; never calculate or guess. Mention confidence, dataQuality and conditional no-new-rain/watering assumption. INSUFFICIENT_DATA means no time estimate. Configured target is not independent agronomic source evidence.")
    public Object getMoistureTrend(@ToolParam(description = "Exact zone code") String zoneCode,
            @ToolParam(required = false, description = "History window in hours, 1–168; omit for configured default 48") Integer windowHours) {
        if (!users.allowToolZone("getMoistureTrend", zoneCode)) {
            return Map.of("error", CurrentUserContext.TOOL_REFUSAL);
        }
        log.info("AI tool invoked: getMoistureTrend(zoneCode={}, windowHours={})", zoneCode, windowHours);
        try {
            return trends.analyze(zoneCode, windowHours);
        } catch (IllegalArgumentException invalid) {
            return Map.of("error",
                    "Không thể phân tích khoảng dữ liệu này. windowHours phải từ 1 đến 168, tối đa 50000 số đo; hãy chọn khoảng ngắn hơn.");
        }
    }
}
