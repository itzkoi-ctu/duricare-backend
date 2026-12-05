package ctu.project.duricare.telemetry.mqtt.dto;

import java.util.Arrays;
import java.util.Optional;

import ctu.project.duricare.telemetry.dto.SensorType;

/** Wire units are exact; these are not agronomic targets or conversion factors. */
public enum MqttSoilMetric {
    PH("soil_ph", SensorType.SOIL_PH, "NONE"),
    EC("soil_ec", SensorType.SOIL_EC, "µS/cm"),
    N("soil_n", SensorType.SOIL_N, "mg/kg"),
    P("soil_p", SensorType.SOIL_P, "mg/kg"),
    K("soil_k", SensorType.SOIL_K, "mg/kg");

    private final String field;
    private final SensorType type;
    private final String unit;

    MqttSoilMetric(String field, SensorType type, String unit) {
        this.field = field;
        this.type = type;
        this.unit = unit;
    }

    public String field() { return field; }
    public SensorType type() { return type; }
    public String unit() { return unit; }

    public static Optional<MqttSoilMetric> forType(SensorType type) {
        return Arrays.stream(values()).filter(metric -> metric.type == type).findFirst();
    }
}
