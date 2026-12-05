package ctu.project.duricare.telemetry.mqtt.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;

import ctu.project.duricare.telemetry.mqtt.client.MqttMessageListener;

@Slf4j
@Configuration
@RequiredArgsConstructor
public class MqttConfig {

    @Value("${mqtt.broker-url}")
    private String brokerUrl;

    @Value("${mqtt.username}")
    private String username;

    @Value("${mqtt.password}")
    private String password;

    @Value("${mqtt.topic-filter:durian/+/sensors}")
    private String topicFilter;

    private final MqttMessageListener listener;

    @Bean
    @DependsOn("mqttSoilPolicy")
    public MqttClient mqttClient() throws MqttException {
        String clientId = "duricare-backend-" + System.currentTimeMillis();
        MqttClient client = new MqttClient(brokerUrl, clientId, new MemoryPersistence());

        MqttConnectOptions options = new MqttConnectOptions();
        options.setUserName(username);
        options.setPassword(password.toCharArray());
        options.setAutomaticReconnect(true);
        options.setCleanSession(true);
        options.setConnectionTimeout(10);

        client.setCallback(listener);
        client.connect(options);
        client.subscribe(topicFilter);
        log.info("Subscribed topic: {}", topicFilter);
        return client;

    }

}
