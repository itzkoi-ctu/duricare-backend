package ctu.project.duricare.assistant.tool;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.weather.dto.WeatherRequests;
import ctu.project.duricare.weather.dto.WeatherTypes;
import ctu.project.duricare.weather.service.IWeatherHistoryService;

/** Query-only tool: creation of a local audit receipt never fetches a provider. */
public final class WeatherEvidenceTool {
    public record Result(String zoneCode, UUID receiptId, String receiptSha256, Long farmId, Long locationRevision,
            Instant knownAt, List<WeatherTypes.Summary> windows, String error) {
    }
    private final CurrentUserContext users;
    private final ZoneRepository zones;
    private final IWeatherHistoryService history;
    public WeatherEvidenceTool(CurrentUserContext users, ZoneRepository zones, IWeatherHistoryService history) {
        this.users = users;
        this.zones = zones;
        this.history = history;
    }
    @Tool(name = "getWeatherEvidence", description = "Read stored model-derived historical precipitation for the last24 completed UTC hours and one forecast capture for the next48 complete UTC hours for this exact zone's farm. Returns Java-computed totals only when coverage is AVAILABLE; PARTIAL/STALE/UNAVAILABLE totals are unknown. Historical forecast/reanalysis is not station measurement or proof of replenished soil. No live provider fetch. Use for weather/irrigation evidence, not raw sensor-only questions. Never add/estimate missing values or use LEGACY_CALENDAR_2D as rolling48h or past rain.")
    public Result getWeatherEvidence(@ToolParam(description = "Exact authorized DuriCare zone code") String zoneCode) {
        if (!users.allowToolZone("getWeatherEvidence", zoneCode)) {
            return empty(zoneCode, CurrentUserContext.TOOL_REFUSAL);
        }
        try {
            Long farm = zones.findFarmIdByCode(zoneCode).orElse(null);
            if (farm == null) {
                return empty(zoneCode, "WEATHER_UNAVAILABLE");
            }
            users.assertFarmAccess(farm);
            var request = new WeatherRequests.EvidenceRequest(
                    List.of(new WeatherRequests.SummaryRequest("PAST", 24, WeatherTypes.Kind.HISTORICAL_FORECAST, null),
                            new WeatherRequests.SummaryRequest("FUTURE", 48, null, null)),
                    null, null);
            var receipt = history.evidence(farm, UUID.randomUUID(), request);
            return new Result(zoneCode, receipt.receiptId(), receipt.receiptSha256(), farm, receipt.locationRevision(),
                    receipt.knownAt(), receipt.windows(), null);
        } catch (RuntimeException unavailable) {
            return empty(zoneCode, "WEATHER_UNAVAILABLE");
        }
    }
    private static Result empty(String zone, String code) {
        return new Result(zone, null, null, null, null, null, List.of(), code);
    }
}
