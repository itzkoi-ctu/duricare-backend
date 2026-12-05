package ctu.project.duricare.telemetry.mqtt;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.ObjectMapper;

import ctu.project.duricare.alerting.service.HardAlertRuleEngine;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.mqtt.client.MqttMessageListener;
import ctu.project.duricare.telemetry.mqtt.service.MqttRoutingValidator;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;
import ctu.project.duricare.telemetry.repository.SensorRepository;
import ctu.project.duricare.telemetry.service.ISensorIngestService;
import ctu.project.duricare.telemetry.service.SensorIngestService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.same;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Real listener, routing guard and ingestion service; repositories and alert side effects are mocked.
 */
class MqttMessageListenerTest {
    final ZoneRepository zones = mock(ZoneRepository.class);
    final SensorRepository sensors = mock(SensorRepository.class);
    final SensorReadingRepository readings = mock(SensorReadingRepository.class);
    final HardAlertRuleEngine alerts = mock(HardAlertRuleEngine.class);
    final MqttMessageListener listener = new MqttMessageListener(
            new SensorIngestService(zones, sensors, readings, alerts), new MqttRoutingValidator("durian/+/sensors"));
    final List<SensorReading> saved = new ArrayList<>();
    final Logger logger = (Logger) LoggerFactory.getLogger(MqttMessageListener.class);
    final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    final ObjectMapper json = new ObjectMapper();

    @BeforeEach
    void setup() {
        logs.start();
        logger.addAppender(logs);
        when(readings.save(any())).thenAnswer(call -> {
            saved.add(call.getArgument(0));
            return call.getArgument(0);
        });
    }

    @AfterEach
    void detachLogCapture() {
        logger.detachAppender(logs);
        logs.stop();
    }

    Zone configuredZone(String code, long zoneId, long farmId) {
        var farm = Farm.builder().id(farmId).name("TEST-farm-" + farmId).build();
        var zone = Zone.builder().id(zoneId).code(code).farm(farm).build();
        when(zones.findByCode(code)).thenReturn(Optional.of(zone));
        for (var type : List.of(SensorType.TEMPERATURE, SensorType.HUMIDITY, SensorType.SOIL_MOISTURE)) {
            var sensor = new Sensor();
            sensor.setId(zoneId * 10 + type.ordinal());
            sensor.setZone(zone);
            sensor.setType(type);
            when(sensors.findByZoneCodeAndType(code, type)).thenReturn(Optional.of(sensor));
        }
        return zone;
    }

    MqttMessage body(String zone, double value) {
        return message(json.writeValueAsString(Map.of("zone", zone, "temperature", value, "humidity", value + 1,
                "soil_moisture", value + 2, "timestamp", 123456L)));
    }

    static MqttMessage message(String value) {
        return new MqttMessage(value.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void twoDevicesInDifferentFarmsPersistOnlyTheirOwnThreeSensorsAndAlertContexts() {
        var a = configuredZone("ZONE-MQTT-01", 101, 11);
        var b = configuredZone("ZONE-MQTT-02", 202, 22);
        Instant before = Instant.now();
        listener.messageArrived("durian/ZONE-MQTT-01/sensors", body(a.getCode(), 25));
        listener.messageArrived("durian/ZONE-MQTT-02/sensors", body(b.getCode(), 30));
        assertThat(saved).hasSize(6);
        assertThat(saved.subList(0, 3)).extracting(r -> r.getSensor().getZone()).containsOnly(a);
        assertThat(saved.subList(3, 6)).extracting(r -> r.getSensor().getZone()).containsOnly(b);
        assertThat(saved).extracting(SensorReading::getValue).containsExactly(25.0, 26.0, 27.0, 30.0, 31.0, 32.0);
        assertThat(saved).allSatisfy(row -> {
            assertThat(row.getSource()).isNull();
            assertThat(row.getExternalId()).isNull();
            assertThat(row.getRecordAt()).isBetween(before, Instant.now());
            verify(alerts).check(same(row.getSensor()), same(row));
        });
        verify(readings, times(6)).save(any());
        verifyNoMoreInteractions(alerts);
    }

    @Test
    void crossZoneInjectionDoesNotEvenLookUpThePayloadZone() {
        listener.messageArrived("durian/ZONE-MQTT-01/sensors", body("ZONE-MQTT-02", 30));
        verifyNoInteractions(zones, sensors, readings, alerts);
        assertThat(logs.list).extracting(ILoggingEvent::getFormattedMessage)
                .containsExactly("MQTT message rejected reason=TOPIC_ZONE_MISMATCH");
    }

    @Test
    void malformedAndOutsideFilterTopicsHaveNoPersistenceOrAlerts() {
        for (String topic : new String[]{"durian/ZONE-MQTT-01", "durian//sensors", "durian/+/sensors",
                "durian/ZONE-MQTT-01/sensors/extra", "another/ZONE-MQTT-01/sensors"}) {
            listener.messageArrived(topic, body("ZONE-MQTT-01", 30));
        }
        verifyNoInteractions(zones, sensors, readings, alerts);
    }

    @Test
    void missingBlankInvalidAndNullPayloadZonesAreRejectedBeforeLookup() {
        for (String body : new String[]{"{}", "null", "{\"zone\":null}", "{\"zone\":\" \"}", "{\"zone\":\"ZONE/02\"}",
                "{\"zone\":\"ZONE\\n02\"}"}) {
            listener.messageArrived("durian/ZONE-MQTT-01/sensors", message(body));
        }
        verifyNoInteractions(zones, sensors, readings, alerts);
    }

    @Test
    void unknownZoneAndMissingSensorNeverProvisionAnything() {
        listener.messageArrived("durian/TEST-unknown/sensors", body("TEST-unknown", 30));
        verifyNoInteractions(sensors, readings, alerts);
        verify(zones, never()).save(any());
        var zone = Zone.builder().id(1L).code("TEST-no-sensors").build();
        when(zones.findByCode(zone.getCode())).thenReturn(Optional.of(zone));
        listener.messageArrived("durian/TEST-no-sensors/sensors", body(zone.getCode(), 30));
        verifyNoInteractions(readings, alerts);
        verify(sensors, never()).save(any());
    }

    @Test
    void invalidJsonMissingMessageAndProcessingErrorsAreContainedWithoutSensitiveLogs() {
        String secret = "TEST-sensitive-password";
        listener.messageArrived("durian/ZONE-MQTT-01/sensors", message("{\"zone\":\"" + secret));
        listener.messageArrived("durian/ZONE-MQTT-01/sensors", null);
        var service = mock(ISensorIngestService.class);
        doThrow(new IllegalStateException(secret)).when(service).process(any(), anyString());
        new MqttMessageListener(service, new MqttRoutingValidator("durian/+/sensors"))
                .messageArrived("durian/ZONE-MQTT-01/sensors", body("ZONE-MQTT-01", 30));
        listener.connectionLost(new IllegalStateException(secret));
        listener.connectionLost(null);
        assertThat(logs.list).allSatisfy(event -> {
            assertThat(event.getFormattedMessage()).doesNotContain(secret, "ZONE-MQTT-01", "temperature", "{", "}")
                    .hasSizeLessThan(120);
            assertThat(event.getThrowableProxy()).isNull();
        });
        verifyNoInteractions(zones, sensors, readings, alerts);
    }

    @Test
    void acceptedMessageIsNotLoggedAsRawPayload() {
        configuredZone("ZONE-MQTT-01", 1, 1);
        listener.messageArrived("durian/ZONE-MQTT-01/sensors", body("ZONE-MQTT-01", 30));
        assertThat(saved).hasSize(3);
        assertThat(logs.list).isEmpty();
    }
}
