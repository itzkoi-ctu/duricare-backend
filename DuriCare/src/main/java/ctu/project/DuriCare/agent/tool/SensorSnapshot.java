package ctu.project.DuriCare.agent.tool;

public record SensorSnapshot(
        Double temperature,
        Double humidity,
        Double soilMoisture,
        String zoneCode, String error) {
    public SensorSnapshot(Double temperature, Double humidity, Double soilMoisture, String zoneCode) {
        this(temperature, humidity, soilMoisture, zoneCode, null);
    }
}
