package ctu.project.duricare.telemetry.mqtt.dto;

import java.util.List;

import ctu.project.duricare.telemetry.dto.SensorRequest;

/** Validation outcomes contain only bounded metric enums and safe reason codes. */
public record MqttDecodedMessage(SensorRequest legacy, List<Value> soil, List<Refusal> refused) {
    public MqttDecodedMessage {
        soil = List.copyOf(soil);
        refused = List.copyOf(refused);
    }

    public record Value(MqttSoilMetric metric, double value) { }
    public record Refusal(MqttSoilMetric metric, String code) { }
}
