package ctu.project.duricare.telemetry.mqtt.service;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import ctu.project.duricare.alerting.service.HardAlertRuleEngine;
import ctu.project.duricare.telemetry.mqtt.config.MqttSoilSettings;
import ctu.project.duricare.telemetry.mqtt.dto.MqttDecodedMessage;
import ctu.project.duricare.telemetry.repository.SensorRepository;

@Service
public class MqttSoilIngestService {
    private static final Logger LOG = LoggerFactory.getLogger(MqttSoilIngestService.class);
    private final MqttSoilSettings settings;
    private final SensorRepository sensors;
    private final IMqttSoilAcquisition acquisition;
    private final HardAlertRuleEngine alerts;
    private final Clock clock;

    public MqttSoilIngestService(MqttSoilSettings settings, SensorRepository sensors,
            IMqttSoilAcquisition acquisition, HardAlertRuleEngine alerts, @Qualifier("iotLabClock") Clock clock) {
        this.settings = settings;
        this.sensors = sensors;
        this.acquisition = acquisition;
        this.alerts = alerts;
        this.clock = clock;
    }

    public boolean enabled() { return settings.enabled(); }

    public void process(MqttDecodedMessage message, String topic, boolean retained) {
        if (!settings.enabled()) {
            return;
        }
        message.refused().forEach(r -> LOG.warn("MQTT soil rejected metric={} reason={}", r.metric(), r.code()));
        for (var entry : message.soil()) {
            if (retained) {
                LOG.warn("MQTT soil rejected metric={} reason=MS_RETAINED_UNSUPPORTED", entry.metric());
                continue;
            }
            var sensor = sensors.findByZoneCodeAndType(message.legacy().getZone(), entry.metric().type());
            if (sensor.isEmpty()) {
                LOG.warn("MQTT soil rejected metric={} reason=MS_SENSOR_MISSING", entry.metric());
                continue;
            }
            if (!entry.metric().unit().equals(sensor.get().getUnit())) {
                LOG.warn("MQTT soil rejected metric={} reason=MS_UNIT_MISMATCH", entry.metric());
                continue;
            }
            var saved = acquisition.ingest(topic, sensor.get(), entry.value(), clock.instant());
            saved.ifPresent(reading -> alerts.check(sensor.get(), reading));
        }
    }
}
