package ctu.project.DuriCare.device.service;

import ctu.project.DuriCare.device.alert.HardAlertRuleEngine;
import ctu.project.DuriCare.device.dto.SensorRequest;
import ctu.project.DuriCare.device.entity.Sensor;
import ctu.project.DuriCare.device.entity.SensorReading;
import ctu.project.DuriCare.device.entity.Zone;
import ctu.project.DuriCare.device.enums.SensorType;
import ctu.project.DuriCare.device.repository.SensorReadingRepository;
import ctu.project.DuriCare.device.repository.SensorRepository;
import ctu.project.DuriCare.device.repository.ZoneRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Optional;

@Service
public class SensorIngestService implements ISensorIngestService {

    private static final Logger log = LoggerFactory.getLogger(SensorIngestService.class);
    private final ZoneRepository zoneRepository;

    private final SensorRepository sensorRepository;

    private final SensorReadingRepository sensorReadingRepository;
    private final HardAlertRuleEngine hardAlertRuleEngine;
    private final ctu.project.DuriCare.device.mqtt.MqttIdentityAdapter identity;

    public SensorIngestService(ZoneRepository zones, SensorRepository sensors, SensorReadingRepository readings, HardAlertRuleEngine alerts) {
        this(zones, sensors, readings, alerts, null);
    }

    @Autowired
    public SensorIngestService(ZoneRepository zones, SensorRepository sensors, SensorReadingRepository readings, HardAlertRuleEngine alerts, ctu.project.DuriCare.device.mqtt.MqttIdentityAdapter identity) {
        this.zoneRepository = zones;
        this.sensorRepository = sensors;
        this.sensorReadingRepository = readings;
        this.hardAlertRuleEngine = alerts;
        this.identity = identity;
    }

    @Override
    public void process(SensorRequest payload) {
        process(payload, null);
    }

    @Override
    public void process(SensorRequest payload, String topic) {
        Optional<Zone> zone = zoneRepository.findByCode(payload.getZone());
        if (zone.isEmpty()) {
            log.warn("Zone is not registered: {}", payload.getZone());
            return;
        }

        String zoneCode = zone.get().getCode();
        ingestOne(zoneCode, SensorType.TEMPERATURE, payload.getTemperature(), topic);
        ingestOne(zoneCode, SensorType.HUMIDITY, payload.getHumidity(), topic);
        ingestOne(zoneCode, SensorType.SOIL_MOISTURE, payload.getSoil_moisture(), topic);


    }

    private void ingestOne(String zoneCode, SensorType type, Double value, String topic) {
        if (value == null) return;
        Optional<Sensor> sensorOpt = sensorRepository.findByZoneCodeAndType(zoneCode, type);
        if (sensorOpt.isEmpty()) {
            log.warn("The zone {} do not have this sensor: {}", zoneCode, type);
            return;
        }

        Sensor sensor = sensorOpt.get();

        Instant received = Instant.now();
        if (identity != null) {
            var acquired = identity.ingest(topic, sensor, value, received);
            if (acquired.isPresent()) {
                hardAlertRuleEngine.check(sensor, acquired.get());
                return;
            }
        }
        SensorReading reading = new SensorReading();
        reading.setSensor(sensor);
        reading.setValue(value);
        reading.setRecordAt(received);
        sensorReadingRepository.save(reading);
        hardAlertRuleEngine.check(sensor, reading);
    }
}
