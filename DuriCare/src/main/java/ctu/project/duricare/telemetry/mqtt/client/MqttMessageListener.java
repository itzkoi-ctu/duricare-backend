package ctu.project.duricare.telemetry.mqtt.client;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallback;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import ctu.project.duricare.telemetry.dto.SensorRequest;
import ctu.project.duricare.telemetry.mqtt.service.MqttRoutingValidator;
import ctu.project.duricare.telemetry.service.ISensorIngestService;

@Slf4j
@Component
@RequiredArgsConstructor
public class MqttMessageListener implements MqttCallback {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ISensorIngestService sensorIngestService;
    private final MqttRoutingValidator routing;

    @Override
    public void connectionLost(Throwable cause) {
        log.warn("MQTT connection lost (details redacted)");
    }

    @Override
    public void messageArrived(String topic, MqttMessage message) {
        if (message == null) {
            log.warn("MQTT message rejected reason=MISSING_MESSAGE");
            return;
        }
        SensorRequest payload;
        try {
            payload = objectMapper.readValue(message.getPayload(), SensorRequest.class);
        } catch (Exception invalid) {
            log.warn("MQTT message rejected reason=INVALID_JSON");
            return;
        }
        try {
            var rejection = routing.rejection(topic, payload == null ? null : payload.getZone());
            if (rejection != null) {
                log.warn("MQTT message rejected reason={}", rejection);
                return;
            }
            sensorIngestService.process(payload, topic);
        } catch (Exception failure) {
            // Parser/service exception messages can contain untrusted payloads or sensitive details.
            log.error("MQTT message processing failed (details redacted)");
        }
    }

    @Override
    public void deliveryComplete(IMqttDeliveryToken token) {

    }
}
