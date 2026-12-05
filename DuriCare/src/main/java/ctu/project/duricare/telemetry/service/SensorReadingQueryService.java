package ctu.project.duricare.telemetry.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import ctu.project.duricare.telemetry.mqtt.repository.MqttSoilRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.platform.config.ApiHistoryLimits;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;
import ctu.project.duricare.telemetry.dto.SensorReadingResponse;
import ctu.project.duricare.telemetry.dto.SensorResponse;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;
import ctu.project.duricare.telemetry.repository.SensorRepository;

@Service
@Slf4j
public class SensorReadingQueryService {
    private final SensorRepository sensorRepository;
    private final SensorReadingRepository sensorReadingRepository;
    private final ZoneRepository zoneRepository;
    private final ApiHistoryLimits historyLimits;
    private final MqttSoilRepository soil;

    public SensorReadingQueryService(SensorRepository sensorRepository, SensorReadingRepository sensorReadingRepository, ZoneRepository zoneRepository, ApiHistoryLimits historyLimits) {
        this(sensorRepository, sensorReadingRepository, zoneRepository, historyLimits, null);
    }

    @Autowired
    public SensorReadingQueryService(SensorRepository sensorRepository, SensorReadingRepository sensorReadingRepository, ZoneRepository zoneRepository, ApiHistoryLimits historyLimits, MqttSoilRepository soil) {
        this.sensorRepository = sensorRepository;
        this.sensorReadingRepository = sensorReadingRepository;
        this.zoneRepository = zoneRepository;
        this.historyLimits = historyLimits;
        this.soil = soil;
    }


    @Transactional(readOnly = true)
    public List<SensorResponse> getSensors(String zoneCode) {
        ensureZoneExists(zoneCode);
        return sensorRepository.findByZoneCode(zoneCode).stream().map(this::toSensorResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<SensorReadingResponse> getReadings(String zoneCode, SensorType type, Instant from, Instant to) {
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
            readings = sensorReadingRepository.findApiHistoryBetween(zoneCode, type, from, to, page);
        } else if (from != null) {
            readings = sensorReadingRepository.findApiHistoryFrom(zoneCode, type, from, page);
        } else if (to != null) {
            readings = sensorReadingRepository.findApiHistoryTo(zoneCode, type, to, page);
        } else {
            readings = sensorReadingRepository.findApiHistory(zoneCode, type, page);
        }
        if (readings.size() > historyLimits.getSensorMaxRecords()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Sensor history exceeds "
                    + historyLimits.getSensorMaxRecords() + " readings; request a smaller time range.");
        }
        if (soil != null) { soil.annotate(readings); }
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
        if (soil != null) { soil.annotate(List.of(reading)); }
        return toReadingResponse(reading);
    }

    private void ensureZoneExists(String zoneCode) {
        if (!zoneRepository.findByCode(zoneCode).isPresent()) {
            throw new ResourceNotFoundException("Zone not found: " + zoneCode);
        }
    }

    private SensorResponse toSensorResponse(Sensor sensor) {
        return new SensorResponse(sensor.getId(), sensor.getZone() == null ? null : sensor.getZone().getCode(),
                sensor.getType(), sensor.getUnit());
    }

    private SensorReadingResponse toReadingResponse(SensorReading reading) {
        return new SensorReadingResponse(reading.getId(),
                reading.getSensor() == null ? null : reading.getSensor().getId(), reading.getValue(),
                reading.getRecordAt(), reading.getSource(), reading.getDataBasis(),
                reading.getSourceStreamId() == null ? null : reading.getSourceStreamId().toString(),
                reading.getSourceAssignmentId() == null ? null : reading.getSourceAssignmentId().toString(),
                reading.getObservedUnit(), reading.getTimeBasis(), reading.getIdentityAssurance());
    }
}
