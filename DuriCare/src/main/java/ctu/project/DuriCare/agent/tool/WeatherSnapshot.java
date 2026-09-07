package ctu.project.DuriCare.agent.tool;

public record WeatherSnapshot(
        Double currentTemperature,
        Boolean rainExpectedNext48h,
        Double totalRainfallMm,
        String zoneCode) {
}
