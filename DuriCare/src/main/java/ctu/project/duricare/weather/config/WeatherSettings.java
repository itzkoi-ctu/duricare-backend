package ctu.project.duricare.weather.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import ctu.project.duricare.weather.exception.WeatherFailure;

@Component
public record WeatherSettings(boolean history, boolean collector, boolean backfill, boolean aiEvidence) {
    public WeatherSettings(@Value("${weather.history.enabled:false}") boolean history,
            @Value("${weather.collector.enabled:false}") boolean collector,
            @Value("${weather.backfill.enabled:false}") boolean backfill,
            @Value("${weather.ai-evidence.enabled:false}") boolean aiEvidence) {
        if (!history && (collector || backfill || aiEvidence)) {
            throw new IllegalStateException("WEATHER_HISTORY_REQUIRED");
        }
        this.history = history;
        this.collector = collector;
        this.backfill = backfill;
        this.aiEvidence = aiEvidence;
    }
    public void requireHistory() {
        if (!history) {
            throw new WeatherFailure(503, "weather_feature_disabled");
        }
    }
}
