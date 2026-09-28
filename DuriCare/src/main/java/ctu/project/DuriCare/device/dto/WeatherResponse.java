package ctu.project.DuriCare.device.dto;

import java.time.Instant;

public record WeatherResponse(
        Double temperature,
        Double humidity,
        Integer weatherCode,
        Integer precipitationProbabilityToday,
        Double expectedRainMm48h,
        Instant fetchedAt,
        String source) {

    public static final String DEFAULT_SOURCE = "Open-Meteo";

    public WeatherResponse(
            Double temperature,
            Double humidity,
            Integer weatherCode,
            Integer precipitationProbabilityToday,
            Double expectedRainMm48h,
            Instant fetchedAt) {
        this(temperature, humidity, weatherCode, precipitationProbabilityToday, expectedRainMm48h, fetchedAt, DEFAULT_SOURCE);
    }
}
