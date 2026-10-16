package ctu.project.DuriCare.agent.tool;

public record SensorSnapshot(
        Double temperature,
        Double humidity,
        Double soilMoisture,
        String zoneCode, String error,
        java.time.Instant temperatureRecordedAt,
        java.time.Instant humidityRecordedAt,
        java.time.Instant soilMoistureRecordedAt) {
    public SensorSnapshot(Double temperature, Double humidity, Double soilMoisture, String zoneCode, String error) {
        this(temperature, humidity, soilMoisture, zoneCode, error, null, null, null);
    }
    public SensorSnapshot(Double temperature, Double humidity, Double soilMoisture, String zoneCode) {
        this(temperature, humidity, soilMoisture, zoneCode, null);
    }
}
