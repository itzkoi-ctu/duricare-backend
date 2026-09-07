package ctu.project.DuriCare.agent.tool;

public record SensorSnapshot(
        Double temperature,
        Double humidity,
        Double soilMoisture,
        String zoneCode) {
}
