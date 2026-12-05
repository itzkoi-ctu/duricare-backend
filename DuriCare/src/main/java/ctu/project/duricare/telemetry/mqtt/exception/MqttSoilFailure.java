package ctu.project.duricare.telemetry.mqtt.exception;

import java.util.List;

public final class MqttSoilFailure extends RuntimeException {
    private final int status;
    private final List<Field> fields;

    public record Field(String field, String message) { }

    public MqttSoilFailure(int status, String code) {
        this(status, code, List.of());
    }

    public MqttSoilFailure(int status, String code, List<Field> fields) {
        super(code);
        this.status = status;
        this.fields = List.copyOf(fields);
    }

    public int status() { return status; }
    public List<Field> fields() { return fields; }

    public static MqttSoilFailure invalid(String field) {
        return new MqttSoilFailure(400, "MS_VALIDATION", List.of(new Field(field, "INVALID")));
    }
}
