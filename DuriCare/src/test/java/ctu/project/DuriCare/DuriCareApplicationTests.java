package ctu.project.DuriCare;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {"iotlab.enabled=false", "jwt.allow-ephemeral-key=true", "spring.profiles.active=local", "spring.security.user.password=TEST-unused-password"})
@ctu.project.DuriCare.testing.IsolatedDatabaseTest
class DuriCareApplicationTests {
    @org.springframework.test.context.bean.override.mockito.MockitoBean(name = "mqttClient")
    org.eclipse.paho.client.mqttv3.MqttClient mqtt;
    @org.springframework.test.context.bean.override.mockito.MockitoBean
    ctu.project.DuriCare.notification.NotificationSender notifications;

    @Test
    void contextLoads() {
    }

}
