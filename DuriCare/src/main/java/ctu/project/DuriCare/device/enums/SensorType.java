package ctu.project.DuriCare.device.enums;

public enum SensorType {
    TEMPERATURE,
    HUMIDITY,
    SOIL_MOISTURE,
    SOIL_PH,
    SOIL_EC,
    SOIL_N,
    SOIL_P,
    SOIL_K,
    BATTERY_VOLTAGE;

    public boolean isSoilChemistry() {
        return this == SOIL_PH || this == SOIL_EC || this == SOIL_N || this == SOIL_P || this == SOIL_K;
    }

    public boolean isMappingCreated() {
        return isSoilChemistry() || this == BATTERY_VOLTAGE;
    }
}
