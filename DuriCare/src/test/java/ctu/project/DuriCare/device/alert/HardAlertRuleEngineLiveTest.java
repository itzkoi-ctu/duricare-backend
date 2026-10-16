package ctu.project.DuriCare.device.alert;

import java.time.Instant;
import java.util.UUID;

import ctu.project.DuriCare.device.entity.Zone;
import ctu.project.DuriCare.device.entity.Sensor;
import ctu.project.DuriCare.device.entity.SensorReading;
import ctu.project.DuriCare.device.enums.AlertSource;
import ctu.project.DuriCare.device.enums.SensorType;
import ctu.project.DuriCare.device.repository.AlertRepository;
import ctu.project.DuriCare.device.repository.ZoneRepository;
import ctu.project.DuriCare.notification.NotificationSender;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/**
 * Opt-in real PostgreSQL verification; test rows roll back and no Telegram/MQTT is sent.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"agentic-alert.initial-delay-ms=86400000", "knowledge.ingest-on-startup=false"})
@EnabledIfEnvironmentVariable(named = "DURICARE_LIVE_DB_TEST", matches = "true")
@ctu.project.DuriCare.testing.IsolatedDatabaseTest
@Transactional
class HardAlertRuleEngineLiveTest {
    @Autowired
    HardAlertRuleEngine engine;
    @Autowired
    ZoneRepository zones;
    @Autowired
    AlertRepository alerts;
    @MockitoBean
    NotificationSender sender;
    @MockitoBean(name = "mqttClient")
    MqttClient mqtt;

    @Test
    void repeatedViolationCreatesOneRowAndOneNotificationThenRecoveryResolvesIt() {
        Zone zone = zones.saveAndFlush(Zone.builder().code("VERIFY-" + UUID.randomUUID()).name("Rollback-only test").build());
        Sensor sensor = new Sensor();
        sensor.setZone(zone);
        sensor.setType(SensorType.TEMPERATURE);
        SensorReading reading = new SensorReading();
        reading.setRecordAt(Instant.now());
        reading.setValue(35.0);
        for (int i = 0; i < 20; i++) engine.check(sensor, reading);
        alerts.flush();
        assertThat(alerts.findByZoneIdAndSourceAndTypeAndResolvedFalse(zone.getId(), AlertSource.HARD, "TEMPERATURE"))
                .hasSize(1);
        verify(sender, times(1)).send(anyString());
        reading.setValue(27.0);
        engine.check(sensor, reading);
        alerts.flush();
        assertThat(alerts.findByZoneIdAndSourceAndTypeAndResolvedFalse(zone.getId(), AlertSource.HARD, "TEMPERATURE"))
                .isEmpty();
        verify(sender, times(1)).send(anyString());
        System.out.println("LIVE HARD VERIFIED: 20 violations -> 1 row, 1 notification; recovery -> 0 open; transaction rolls back");
    }
}
