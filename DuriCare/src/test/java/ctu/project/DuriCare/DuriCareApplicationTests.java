package ctu.project.DuriCare;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {"iotlab.enabled=false", "jwt.allow-ephemeral-key=true", "spring.profiles.active=local", "spring.security.user.password=TEST-unused-password"})
@ctu.project.DuriCare.testing.IsolatedDatabaseTest
class DuriCareApplicationTests {
    private static final String SCHEMA = "test_gov002_c_" + java.util.UUID.randomUUID().toString().replace("-", "");

    @org.springframework.test.context.DynamicPropertySource
    static void disposableSchema(org.springframework.test.context.DynamicPropertyRegistry properties) throws Exception {
        // The application must validate an explicitly prepared disposable model, never update
        // a blank public schema or depend on a pre-populated shared development database.
        ctu.project.DuriCare.knowledge.governance.GovernanceHttpFixture.createModel(SCHEMA);
        properties.add("spring.jpa.properties.hibernate.default_schema", () -> SCHEMA);
        properties.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @org.junit.jupiter.api.AfterAll
    static void removeOwnedFixture() throws Exception {
        try (var connection = ctu.project.DuriCare.testing.TestDatabaseGuard.connection(); var statement = connection.createStatement()) {
            statement.execute("DROP SCHEMA " + SCHEMA + " CASCADE");
        }
    }

    @org.springframework.test.context.bean.override.mockito.MockitoBean(name = "mqttClient")
    org.eclipse.paho.client.mqttv3.MqttClient mqtt;
    @org.springframework.test.context.bean.override.mockito.MockitoBean
    ctu.project.DuriCare.notification.NotificationSender notifications;

    @Test
    void contextLoads() {
    }

}
