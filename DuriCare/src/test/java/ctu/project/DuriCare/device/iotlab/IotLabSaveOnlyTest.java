package ctu.project.DuriCare.device.iotlab;

import ctu.project.DuriCare.device.alert.*;
import ctu.project.DuriCare.device.entity.*;
import ctu.project.DuriCare.device.dto.SensorRequest;
import ctu.project.DuriCare.device.repository.*;
import ctu.project.DuriCare.device.service.SensorIngestService;
import ctu.project.DuriCare.notification.NotificationSender;

import java.util.*;

import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
import static ctu.project.DuriCare.device.iotlab.IotLabTestSupport.*;

class IotLabSaveOnlyTest {
    @Test
    void directIotLabReadingUsesTheSameHardAlertPathAsMqtt() {
        var trees = mock(TreeRepository.class);
        var alerts = mock(AlertRepository.class);
        var sender = mock(NotificationSender.class);
        var policy = mock(ThresholdPolicy.class);
        var zones = mock(ZoneRepository.class);
        var engine = new HardAlertRuleEngine(trees, alerts, sender, policy, zones, mock(SensorReadingRepository.class), new AlertProperties());
        var reading = new SensorReading();
        reading.setSource("IOTLAB");
        reading.setValue(-999.0);
        var sensor = new Sensor();
        sensor.setZone(mapping(104).getZone());
        when(zones.findByIdForUpdate(sensor.getZone().getId())).thenReturn(Optional.of(sensor.getZone()));
        engine.check(sensor, reading);
        verify(alerts).save(argThat(a -> a.getType().equals("SENSOR_FAULT")));
        verify(sender).send(anyString());
    }

    @Test
    void iotLabWriterOnlyPersistsAndPublishesNoDomainEvents() {
        var readings = mock(SensorReadingRepository.class);
        var writer = new IotLabReadingWriter(readings);
        var capture = org.mockito.ArgumentCaptor.forClass(SensorReading.class);
        writer.insert(new Sensor(), "TEST-id", 26.4, NOW);
        verify(readings).saveAndFlush(capture.capture());
        assertThat(capture.getValue().getSource()).isEqualTo("IOTLAB");
        assertThat(capture.getValue().getRecordAt()).isEqualTo(NOW);
        verifyNoMoreInteractions(readings);
        assertThat(SensorReading.class.getAnnotation(jakarta.persistence.EntityListeners.class)).isNull();
        assertThat(Arrays.stream(SensorReading.class.getDeclaredMethods()).noneMatch(m -> m.isAnnotationPresent(jakarta.persistence.PostPersist.class))).isTrue();
    }

    @Test
    void mqttRetainsThreeReadingsNullSourceAndHardAlertCalls() {
        var zones = mock(ZoneRepository.class);
        var sensors = mock(SensorRepository.class);
        var readings = mock(SensorReadingRepository.class);
        var engine = mock(HardAlertRuleEngine.class);
        var zone = mapping(104).getZone();
        when(zones.findByCode(zone.getCode())).thenReturn(Optional.of(zone));
        when(sensors.findByZoneCodeAndType(eq(zone.getCode()), any())).thenAnswer(i -> {
            var s = new Sensor();
            s.setZone(zone);
            s.setType(i.getArgument(1));
            return Optional.of(s);
        });
        var payload = new SensorRequest();
        payload.setZone(zone.getCode());
        payload.setTemperature(26.4);
        payload.setHumidity(89.9);
        payload.setSoil_moisture(70.0);
        new SensorIngestService(zones, sensors, readings, engine).process(payload);
        var capture = org.mockito.ArgumentCaptor.forClass(SensorReading.class);
        verify(readings, times(3)).save(capture.capture());
        verify(engine, times(3)).check(any(), any());
        assertThat(capture.getAllValues()).allSatisfy(r -> {
            assertThat(r.getSource()).isNull();
            assertThat(r.getExternalId()).isNull();
            assertThat(r.getRecordAt()).isNotNull();
        });
    }

    @Test
    void enabledAlertFlagIsSupportedWhilePerRowWriterHasNoAlertDependency() {
        var p = properties("http://TEST.invalid");
        p.setEvaluateAlerts(true);
        var logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(IotLabProperties.class);
        var logs = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        logs.start();
        logger.addAppender(logs);
        try {
            p.startup();
            assertThat(logs.list).noneSatisfy(e -> assertThat(e.getFormattedMessage()).contains("not implemented", "SAVE-ONLY is enforced"));
            assertThat(logs.list).allSatisfy(e -> assertThat(e.getFormattedMessage()).doesNotContain(p.getPassword(), p.getUsername()));
        } finally {
            logger.detachAppender(logs);
        }
        for (Class<?> type : List.of(IotLabIngestService.class, IotLabReadingWriter.class))
            assertThat(Arrays.stream(type.getDeclaredFields()).map(f -> f.getType().getName()))
                    .noneMatch(name -> name.contains("HardAlert") || name.contains("Notification") || name.contains("ChatClient") || name.contains("ThresholdPolicy") || name.contains("AgentChat"));
    }

    @Test
    void schemaGuardQualifiesDefaultPublicSchemaWithoutRelyingOnSessionSearchPath() {
        var factory = mock(jakarta.persistence.EntityManagerFactory.class);
        when(factory.getProperties()).thenReturn(Map.of());
        var jdbc = mock(org.springframework.jdbc.core.JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), eq("\"public\".sensor_reading"))).thenReturn(true);
        new IotLabDatabaseSafety(factory, jdbc).afterPropertiesSet();
        verify(jdbc).execute(contains("\"public\".iotlab_stream_mapping"));
    }

    @Test
    void schemaGuardFailsClosedWhenActualUniqueConstraintIsAbsent() {
        var factory = mock(jakarta.persistence.EntityManagerFactory.class);
        when(factory.getProperties()).thenReturn(Map.of());
        var jdbc = mock(org.springframework.jdbc.core.JdbcTemplate.class);
        assertThatThrownBy(() -> new IotLabDatabaseSafety(factory, jdbc).afterPropertiesSet()).hasMessage("SCHEMA_SOURCE_EXTERNAL_UNIQUENESS_MISSING");
        verify(jdbc, never()).execute(anyString());
    }
}
