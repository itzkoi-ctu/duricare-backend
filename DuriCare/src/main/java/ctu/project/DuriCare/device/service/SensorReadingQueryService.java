package ctu.project.DuriCare.device.service;

import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.DuriCare.device.dto.SensorReadingResponse;
import ctu.project.DuriCare.device.dto.SensorResponse;
import ctu.project.DuriCare.device.entity.Sensor;
import ctu.project.DuriCare.device.entity.SensorReading;
import ctu.project.DuriCare.device.enums.SensorType;
import ctu.project.DuriCare.device.exception.ResourceNotFoundException;
import ctu.project.DuriCare.device.repository.SensorReadingRepository;
import ctu.project.DuriCare.device.repository.SensorRepository;
import ctu.project.DuriCare.device.repository.ZoneRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class SensorReadingQueryService {
    private final SensorRepository sensorRepository;
    private final SensorReadingRepository sensorReadingRepository;
    private final ZoneRepository zoneRepository;

    @Transactional(readOnly = true)
    public List<SensorResponse> getSensors(String zoneCode) {
        ensureZoneExists(zoneCode);
        return sensorRepository.findByZoneCode(zoneCode).stream().map(this::toSensorResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<SensorReadingResponse> getReadings(
            String zoneCode, SensorType type, Instant from, Instant to) {
        ensureZoneExists(zoneCode);
        List<SensorReading> readings;
        if (from != null && to != null) {
            readings = sensorReadingRepository
                    .findBySensorZoneCodeAndSensorTypeAndRecordAtBetweenOrderByRecordAtAsc(
                            zoneCode, type, from, to);
        } else if (from != null) {
            readings = sensorReadingRepository
                    .findBySensorZoneCodeAndSensorTypeAndRecordAtGreaterThanEqualOrderByRecordAtAsc(
                            zoneCode, type, from);
        } else if (to != null) {
            readings = sensorReadingRepository
                    .findBySensorZoneCodeAndSensorTypeAndRecordAtLessThanEqualOrderByRecordAtAsc(
                            zoneCode, type, to);
        } else {
            readings = sensorReadingRepository
                    .findBySensorZoneCodeAndSensorTypeOrderByRecordAtAsc(zoneCode, type);
        }
        return readings.stream().map(this::toReadingResponse).toList();
    }

    @Transactional(readOnly = true)
    public SensorReadingResponse getLatest(String zoneCode, SensorType type) {
        ensureZoneExists(zoneCode);
        SensorReading reading = sensorReadingRepository
                .findFirstBySensorZoneCodeAndSensorTypeOrderByRecordAtDesc(zoneCode, type)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No reading found for zone " + zoneCode + " and sensor type " + type));
        return toReadingResponse(reading);
    }

    private void ensureZoneExists(String zoneCode) {
        if (!zoneRepository.findByCode(zoneCode).isPresent()) {
            throw new ResourceNotFoundException("Zone not found: " + zoneCode);
        }
    }

    private SensorResponse toSensorResponse(Sensor sensor) {
        return new SensorResponse(
                sensor.getId(),
                sensor.getZone() == null ? null : sensor.getZone().getCode(),
                sensor.getType(),
                sensor.getUnit());
    }

    private SensorReadingResponse toReadingResponse(SensorReading reading) {
        return new SensorReadingResponse(
                reading.getId(),
                reading.getSensor() == null ? null : reading.getSensor().getId(),
                reading.getValue(),
                reading.getRecordAt(),
                reading.getSource());
    }
}
