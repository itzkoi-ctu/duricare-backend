package ctu.project.duricare.telemetry.mqtt.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public record MqttSoilSettings(boolean enabled) {
    public MqttSoilSettings(@Value("${mqtt.soil.enabled:${MQTT_SOIL_ENABLED:false}}") boolean enabled) {
        this.enabled = enabled;
    }
}
