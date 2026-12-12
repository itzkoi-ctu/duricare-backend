package ctu.project.duricare.assistant.config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import lombok.Getter;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ctu.project.duricare.assistant.tool.AlertTool;
import ctu.project.duricare.assistant.tool.CareHistoryTool;
import ctu.project.duricare.assistant.tool.CarePlanPreparationTool;
import ctu.project.duricare.assistant.tool.KnowledgeSearchTool;
import ctu.project.duricare.assistant.tool.MoistureTrendTool;
import ctu.project.duricare.assistant.tool.SensorDataTool;
import ctu.project.duricare.assistant.tool.SoilProfileTool;
import ctu.project.duricare.assistant.tool.WeatherEvidenceTool;
import ctu.project.duricare.assistant.tool.WeatherTool;
import ctu.project.duricare.assistant.tool.ZoneProfileTool;
import ctu.project.duricare.identity.security.CurrentUserContext;

/**
 * One set of existing tool instances and callbacks for every provider and entry point.
 */
@Component
@Getter
public class DuriCareToolRegistry {
    private final SensorDataTool sensors;
    private final WeatherTool weather;
    private final WeatherEvidenceTool weatherEvidence;
    private final KnowledgeSearchTool knowledge;
    private final CareHistoryTool history;
    private final CarePlanPreparationTool carePreparation;
    private final AlertTool alerts;
    private final ZoneProfileTool profile;
    private final MoistureTrendTool trend;
    private final SoilProfileTool soilProfile;
    private final List<ToolCallback> callbacks;

    public DuriCareToolRegistry(SensorDataTool sensors, WeatherTool weather, KnowledgeSearchTool knowledge,
            CareHistoryTool history, AlertTool alerts, ZoneProfileTool profile, MoistureTrendTool trend,
            SoilProfileTool soilProfile, CurrentUserContext users) {
        this(sensors, weather, knowledge, history, alerts, profile, trend, soilProfile, users, null);
    }

    public DuriCareToolRegistry(SensorDataTool sensors, WeatherTool weather, KnowledgeSearchTool knowledge,
            CareHistoryTool history, AlertTool alerts, ZoneProfileTool profile, MoistureTrendTool trend,
            SoilProfileTool soilProfile, CurrentUserContext users,
            ObjectProvider<WeatherEvidenceTool> weatherEvidence) {
        this(sensors, weather, knowledge, history, alerts, profile, trend, soilProfile, users, weatherEvidence, null);
    }

    @Autowired
    public DuriCareToolRegistry(SensorDataTool sensors, WeatherTool weather, KnowledgeSearchTool knowledge,
            CareHistoryTool history, AlertTool alerts, ZoneProfileTool profile, MoistureTrendTool trend,
            SoilProfileTool soilProfile, CurrentUserContext users, ObjectProvider<WeatherEvidenceTool> weatherEvidence,
            ObjectProvider<CarePlanPreparationTool> carePreparation) {
        this.sensors = sensors;
        this.weather = weather;
        this.weatherEvidence = weatherEvidence == null ? null : weatherEvidence.getIfAvailable();
        this.knowledge = knowledge;
        this.history = history;
        this.carePreparation = carePreparation == null ? null : carePreparation.getIfAvailable();
        this.alerts = alerts;
        this.profile = profile;
        this.trend = trend;
        this.soilProfile = soilProfile;
        var instances = new ArrayList<Object>(
                List.of(sensors, weather, knowledge, history, alerts, profile, trend, soilProfile));
        if (this.weatherEvidence != null) {
            instances.add(this.weatherEvidence);
        }
        if (this.carePreparation != null) {
            instances.add(this.carePreparation);
        }
        this.callbacks = Arrays.stream(ToolCallbacks.from(instances.toArray()))
                .map(callback -> (ToolCallback) new AuthorizedToolCallback(callback, users)).toList();
    }
}
