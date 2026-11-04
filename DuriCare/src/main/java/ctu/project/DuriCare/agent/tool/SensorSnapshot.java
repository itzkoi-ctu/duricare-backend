package ctu.project.DuriCare.agent.tool;

public record SensorSnapshot(
        Double temperature,
        Double humidity,
        Double soilMoisture,
        String zoneCode, String error,
        java.time.Instant temperatureRecordedAt,
        java.time.Instant humidityRecordedAt,
        java.time.Instant soilMoistureRecordedAt,
        ctu.project.DuriCare.device.source.SourceReadingEvidence temperatureEvidence,
        ctu.project.DuriCare.device.source.SourceReadingEvidence humidityEvidence,
        ctu.project.DuriCare.device.source.SourceReadingEvidence soilMoistureEvidence) {
    public SensorSnapshot(Double t, Double h, Double s, String zone, String error, java.time.Instant ta, java.time.Instant ha, java.time.Instant sa) {
        this(t, h, s, zone, error, ta, ha, sa, null, null, null);
    }

    public SensorSnapshot(Double temperature, Double humidity, Double soilMoisture, String zoneCode, String error) {
        this(temperature, humidity, soilMoisture, zoneCode, error, null, null, null);
    }

    public SensorSnapshot(Double temperature, Double humidity, Double soilMoisture, String zoneCode) {
        this(temperature, humidity, soilMoisture, zoneCode, null);
    }
}
