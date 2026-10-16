package ctu.project.DuriCare.device.mqtt;

import ctu.project.DuriCare.device.dto.SensorRequest;
import ctu.project.DuriCare.device.service.ISensorIngestService;
import ctu.project.DuriCare.device.service.SensorIngestService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallback;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Slf4j
@Component
@RequiredArgsConstructor
public class MqttMessageListener implements MqttCallback {


    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ISensorIngestService sensorIngestService;


    @Override
    public void connectionLost(Throwable cause) {
        log.warn("MQTT Connection Lost: {}", cause.getMessage());
    }

    @Override
    public void messageArrived(String topic, MqttMessage message) throws Exception {
        String json = new String(message.getPayload());
        log.info("MQTT Arrived message [{}]: {}", topic, json);

        try {
            SensorRequest payload = objectMapper.readValue(json, SensorRequest.class);
            sensorIngestService.process(payload);
        } catch (Exception e) {
            log.error("Error from parse JSON {}: {}", topic, e.getMessage());

        }
    }

    @Override
    public void deliveryComplete(IMqttDeliveryToken token) {

    }
}
