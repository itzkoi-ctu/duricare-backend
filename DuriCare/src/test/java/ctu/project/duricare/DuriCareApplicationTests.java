package ctu.project.duricare;

import java.util.UUID;

import org.eclipse.paho.client.mqttv3.MqttClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import ctu.project.duricare.knowledge.governance.GovernanceHttpFixture;
import ctu.project.duricare.notification.service.NotificationSender;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;

@SpringBootTest(properties = {"iotlab.enabled=false", "jwt.allow-ephemeral-key=true", "spring.profiles.active=local",
        "spring.security.user.password=TEST-unused-password"})
@IsolatedDatabaseTest
class DuriCareApplicationTests {
    private static final String SCHEMA = "test_gov002_c_" + UUID.randomUUID().toString().replace("-", "");

    @DynamicPropertySource
    static void disposableSchema(DynamicPropertyRegistry properties) throws Exception {
        // The application must validate an explicitly prepared disposable model, never update
        // a blank public schema or depend on a pre-populated shared development database.
        GovernanceHttpFixture.createModel(SCHEMA);
        properties.add("spring.jpa.properties.hibernate.default_schema", () -> SCHEMA);
        properties.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @AfterAll
    static void removeOwnedFixture() throws Exception {
        try (var connection = TestDatabaseGuard.connection(); var statement = connection.createStatement()) {
            statement.execute("DROP SCHEMA " + SCHEMA + " CASCADE");
        }
    }

    @MockitoBean(name = "mqttClient")
    MqttClient mqtt;
    @MockitoBean
    NotificationSender notifications;

    @Test
    void contextLoads() {
    }

}
