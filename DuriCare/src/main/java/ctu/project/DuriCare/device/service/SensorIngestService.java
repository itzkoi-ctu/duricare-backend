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
@RequiredArgsConstructor
public class SensorIngestService implements ISensorIngestService {

    private static final Logger log = LoggerFactory.getLogger(SensorIngestService.class);
    private final ZoneRepository zoneRepository;

    private final SensorRepository sensorRepository;

    private final SensorReadingRepository sensorReadingRepository;
    private final HardAlertRuleEngine hardAlertRuleEngine;

    @Override
    public void process(SensorRequest payload) {
        Optional<Zone> zone = zoneRepository.findByCode(payload.getZone());
        if (zone.isEmpty()) {
            log.warn("Zone is not registered: {}", payload.getZone());
            return;
        }

        String zoneCode = zone.get().getCode();
        ingestOne(zoneCode, SensorType.TEMPERATURE, payload.getTemperature());
        ingestOne(zoneCode, SensorType.HUMIDITY, payload.getHumidity());
        ingestOne(zoneCode, SensorType.SOIL_MOISTURE, payload.getSoil_moisture());


    }

    private void ingestOne(String zoneCode, SensorType type, Double value) {
        if (value == null) return;
        Optional<Sensor> sensorOpt = sensorRepository.findByZoneCodeAndType(zoneCode, type);
        if (sensorOpt.isEmpty()) {
            log.warn("The zone {} do not have this sensor: {}", zoneCode, type);
            return;
        }

        Sensor sensor = sensorOpt.get();

        SensorReading reading = new SensorReading();
        reading.setSensor(sensor);
        reading.setValue(value);
        reading.setRecordAt(Instant.now());
        sensorReadingRepository.save(reading);
        hardAlertRuleEngine.check(sensor, reading);
    }
}
