package ctu.project.DuriCare.agent.config;

import java.util.List;

import ctu.project.DuriCare.agent.tool.*;
import lombok.Getter;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Component;

/**
 * One set of existing tool instances and callbacks for every provider and entry point.
 */
@Component
@Getter
public class DuriCareToolRegistry {
    private final SensorDataTool sensors;
    private final WeatherTool weather;
    private final KnowledgeSearchTool knowledge;
    private final CareHistoryTool history;
    private final AlertTool alerts;
    private final ZoneProfileTool profile;
    private final MoistureTrendTool trend;
    private final SoilProfileTool soilProfile;
    private final List<ToolCallback> callbacks;

    public DuriCareToolRegistry(SensorDataTool sensors, WeatherTool weather, KnowledgeSearchTool knowledge,
                                CareHistoryTool history, AlertTool alerts, ZoneProfileTool profile, MoistureTrendTool trend,
                                SoilProfileTool soilProfile, ctu.project.DuriCare.auth.CurrentUserContext users) {
        this.sensors = sensors;
        this.weather = weather;
        this.knowledge = knowledge;
        this.history = history;
        this.alerts = alerts;
        this.profile = profile;
        this.trend = trend;
        this.soilProfile = soilProfile;
        this.callbacks = java.util.Arrays.stream(ToolCallbacks.from(sensors, weather, knowledge, history, alerts, profile, trend, soilProfile))
                .map(callback -> (ToolCallback) new AuthorizedToolCallback(callback, users)).toList();
    }
}
