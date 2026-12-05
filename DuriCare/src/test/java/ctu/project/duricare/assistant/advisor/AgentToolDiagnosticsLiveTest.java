package ctu.project.duricare.assistant.advisor;

import org.eclipse.paho.client.mqttv3.MqttClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.notification.service.NotificationSender;
import ctu.project.duricare.testing.IsolatedDatabaseTest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Real model/tool diagnostic, deliberately opt-in; does not save any alerts.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "agentic-alert.initial-delay-ms=86400000", "knowledge.ingest-on-startup=false"})
@EnabledIfEnvironmentVariable(named = "DURICARE_LIVE_DIAGNOSTIC", matches = "true")
@IsolatedDatabaseTest
class AgentToolDiagnosticsLiveTest {
    @Autowired
    AgentChatService service;
    @Autowired
    CurrentUserContext users;
    @Autowired
    ZoneRepository zones;
    @MockitoBean
    NotificationSender sender;
    @MockitoBean(name = "mqttClient")
    MqttClient mqtt;

    @Test
    void compareAskAndStructuredAssessmentWithTheSameRegisteredClients() {
        try (var scope = users.systemFarm(zones.findFarmIdByCode("zoneA").orElseThrow())) {
            var ask = service.ask("Show only the actual raw sensor readings for zoneA. Call getSensorData.");
            System.out.println("DIAGNOSTIC ASK: " + ask);
            var assessment = service.assess("""
                    Assess zoneA. Growth stage from database: RA_HOA. Check getAlerts first, then
                    getSensorData. Call searchKnowledge to retrieve the actual RA_HOA soil moisture
                    threshold. Consult weather and care history. Do not invent any numbers.
                    Return AgenticAssessment with needsAlert, severity and explanation.
                    Use Vietnamese and cite the sensor values and retrieved threshold.
                    """);
            System.out.println("DIAGNOSTIC ASSESSMENT: " + assessment);
            assertThat(ask.value()).isNotBlank();
            assertThat(assessment.value()).isNotNull();
        }
    }
}
