package ctu.project.DuriCare.agent.tool;

public record WeatherSnapshot(
        Double currentTemperature,
        Boolean rainExpectedNext48h,
        Double totalRainfallMm,
        String zoneCode, String error) {
    public WeatherSnapshot(Double currentTemperature, Boolean rainExpectedNext48h, Double totalRainfallMm, String zoneCode) {
        this(currentTemperature, rainExpectedNext48h, totalRainfallMm, zoneCode, null);
    }
}
