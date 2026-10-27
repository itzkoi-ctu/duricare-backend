package ctu.project.DuriCare.device.service;

import java.time.Instant;
import java.time.Duration;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import ctu.project.DuriCare.config.ApiHistoryLimits;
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
    private final ApiHistoryLimits historyLimits;

    @Transactional(readOnly = true)
    public List<SensorResponse> getSensors(String zoneCode) {
        ensureZoneExists(zoneCode);
        return sensorRepository.findByZoneCode(zoneCode).stream().map(this::toSensorResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<SensorReadingResponse> getReadings(
            String zoneCode, SensorType type, Instant from, Instant to) {
        ensureZoneExists(zoneCode);
        if (from != null && to != null) {
            if (from.isAfter(to)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "from must be before or equal to to.");
            }
            if (Duration.between(from, to).compareTo(Duration.ofDays(historyLimits.getSensorMaxDays())) > 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Sensor history range must not exceed " + historyLimits.getSensorMaxDays() + " days.");
            }
        }
        var page = PageRequest.of(0, historyLimits.getSensorMaxRecords() + 1);
        List<SensorReading> readings;
        if (from != null && to != null) {
            readings = sensorReadingRepository
                    .findApiHistoryBetween(zoneCode, type, from, to, page);
        } else if (from != null) {
            readings = sensorReadingRepository
                    .findApiHistoryFrom(zoneCode, type, from, page);
        } else if (to != null) {
            readings = sensorReadingRepository
                    .findApiHistoryTo(zoneCode, type, to, page);
        } else {
            readings = sensorReadingRepository.findApiHistory(zoneCode, type, page);
        }
        if (readings.size() > historyLimits.getSensorMaxRecords()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Sensor history exceeds " + historyLimits.getSensorMaxRecords()
                            + " readings; request a smaller time range.");
        }
        return readings.stream().map(this::toReadingResponse).toList();
    }

    // Missing metrics are normal for the AI snapshot's enclosing read transaction.
    @Transactional(readOnly = true, noRollbackFor = ResourceNotFoundException.class)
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
