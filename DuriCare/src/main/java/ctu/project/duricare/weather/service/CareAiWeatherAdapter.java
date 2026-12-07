package ctu.project.duricare.weather.service;

import java.time.Instant;

import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import ctu.project.duricare.care.planning.ai.service.CareAiWeatherPort;
import ctu.project.duricare.care.planning.service.CareCommandCodec;
import ctu.project.duricare.care.planning.service.CarePlanDocuments;
import ctu.project.duricare.weather.dto.WeatherTypes.Kind;
import ctu.project.duricare.weather.exception.WeatherFailure;

/** Stored forecast summary only. No provider fetch, backfill, query snapshot write or coordinate disclosure. */
@Component
public final class CareAiWeatherAdapter implements CareAiWeatherPort {
    private final IWeatherHistoryService history;

    public CareAiWeatherAdapter(IWeatherHistoryService history) {
        this.history = history;
    }

    @Override
    public JsonNode snapshot(long farm, Instant capturedAt) {
        try {
            var summary = history.summary(farm, "FUTURE", 48, Kind.FORECAST, capturedAt, null, null);
            var result = CarePlanDocuments.object().put("handle", "observation-weather").put("semantics",
                    "STORED_FORECAST_NOT_OBSERVED_RAIN");
            result.set("summary", CareCommandCodec.JSON.valueToTree(summary));
            return result;
        } catch (WeatherFailure unavailable) {
            return CarePlanDocuments.object().put("handle", "observation-weather").put("status", "UNAVAILABLE")
                    .put("semantics", "MISSING_WEATHER_NEVER_ASSUMED_DRY");
        }
    }
}
