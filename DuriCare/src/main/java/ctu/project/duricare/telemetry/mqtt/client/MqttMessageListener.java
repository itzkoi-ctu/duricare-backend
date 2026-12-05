package ctu.project.duricare.telemetry.mqtt.client;

import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallback;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Autowired;

import ctu.project.duricare.telemetry.mqtt.dto.MqttDecodedMessage;
import ctu.project.duricare.telemetry.mqtt.service.MqttPayloadDecoder;
import ctu.project.duricare.telemetry.mqtt.service.MqttSoilIngestService;
import ctu.project.duricare.telemetry.mqtt.service.MqttRoutingValidator;
import ctu.project.duricare.telemetry.service.ISensorIngestService;

@Slf4j
@Component
public class MqttMessageListener implements MqttCallback {

    private final ISensorIngestService sensorIngestService;
    private final MqttRoutingValidator routing;
    private final MqttPayloadDecoder decoder;
    private final MqttSoilIngestService soil;

    public MqttMessageListener(ISensorIngestService service, MqttRoutingValidator routing) {
        this(service, routing, new MqttPayloadDecoder(), null);
    }

    @Autowired
    public MqttMessageListener(ISensorIngestService service, MqttRoutingValidator routing,
            MqttPayloadDecoder decoder, MqttSoilIngestService soil) {
        this.sensorIngestService = service;
        this.routing = routing;
        this.decoder = decoder;
        this.soil = soil;
    }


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
        MqttDecodedMessage decoded;
        try {
            decoded = decoder.decode(message.getPayload(), soil != null && soil.enabled());
        } catch (Exception invalid) {
            log.warn("MQTT message rejected reason=INVALID_JSON");
            return;
        }
        try {
            var payload = decoded.legacy();
            var rejection = routing.rejection(topic, payload == null ? null : payload.getZone());
            if (rejection != null) {
                log.warn("MQTT message rejected reason={}", rejection);
                return;
            }
            sensorIngestService.process(payload, topic);
            if (soil != null) {
                soil.process(decoded, topic, message.isRetained());
            }
        } catch (Exception failure) {
            // Parser/service exception messages can contain untrusted payloads or sensitive details.
            log.error("MQTT message processing failed (details redacted)");
        }
    }

    @Override
    public void deliveryComplete(IMqttDeliveryToken token) {

    }
}
