package ctu.project.duricare.weather.service;

public final class WeatherEvidenceInstructions {
    private WeatherEvidenceInstructions() {
    }
    public static final String TEXT = """
        WEATHER-001 EVIDENCE: Use getWeatherEvidence for rainfall-time-window claims.
        Its historical forecast and reanalysis are model-derived estimates, not station
        observations or measurements at the farm. Distinguish completed historical
        intervals from future forecast, and quote their exact UTC boundaries/source.
        Only AVAILABLE totalMm is a full fresh-window amount. For PARTIAL, STALE or
        UNAVAILABLE say there is insufficient weather evidence; knownSumMm is not a
        full total. Missing is not zero. Do not add rainfall yourself or borrow an old
        value/capture. Never relabel expired FORECAST as past measured rainfall.
        getWeather is LEGACY_CALENDAR_2D: its field names contain48h but its amount
        sums two calendar days. It cannot support rolling48h or past-rain claims.
        A missing new receipt has no legacy substitute. Weather does not establish
        replenished soil water, prove an unrecorded watering never occurred, or
        authorize irrigation control. Existing sensor, care/trend, knowledge
        provenance and Gate A/B rules remain fully applicable.
        """;
}
