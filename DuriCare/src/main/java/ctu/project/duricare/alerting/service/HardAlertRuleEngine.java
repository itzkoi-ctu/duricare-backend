package ctu.project.duricare.alerting.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.duricare.alerting.config.AlertProperties;
import ctu.project.duricare.alerting.entity.Alert;
import ctu.project.duricare.alerting.entity.AlertSource;
import ctu.project.duricare.alerting.repository.AlertRepository;
import ctu.project.duricare.farm.entity.Tree;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.farm.repository.TreeRepository;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.notification.dto.ZoneNotification;
import ctu.project.duricare.notification.service.NotificationSender;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.policy.SoilThresholdRule;
import ctu.project.duricare.telemetry.policy.ThresholdPolicy;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;
import ctu.project.duricare.telemetry.source.service.SourceEvidenceJson;

@Service
@RequiredArgsConstructor
@Transactional
public class HardAlertRuleEngine {
    private final TreeRepository treeRepository;
    private final AlertRepository alertRepository;
    private final NotificationSender notificationSender;
    private final ThresholdPolicy thresholdPolicy;
    private final ZoneRepository zoneRepository;
    private final SensorReadingRepository readingRepository;
    private final AlertProperties alertProperties;

    public void check(Sensor sensor, SensorReading reading) {
        if (sensor == null || reading == null || sensor.getZone() == null) {
            return;
        }

        // Serialize the existence check, insert and recovery for this zone across workers.
        // Lock the parent row: locking alert rows alone cannot protect an empty result.
        Zone zone = zoneRepository.findByIdForUpdate(sensor.getZone().getId())
                .orElseThrow(() -> new IllegalStateException("Sensor zone no longer exists"));
        Double value = reading.getValue();

        if (sensor.getType() == null || !thresholdPolicy.isPlausible(sensor.getType(), value)) {
            if (!consecutive(sensor, reading, r -> !thresholdPolicy.isPlausible(sensor.getType(), r.getValue()))) {
                return;
            }
            raiseAlertIfNotPresent(zone, "SENSOR_FAULT", "WARNING",
                    "Cảm biến " + (sensor.getType() != null ? sensor.getType() : "UNKNOWN")
                            + " ghi nhận giá trị không hợp lệ: " + value,
                    reading, sensor);
            return;
        }

        resolveOpenHardAlerts(zone, "SENSOR_FAULT");

        switch (sensor.getType()) {
            case SOIL_MOISTURE -> checkSoilMoisture(zone, sensor, reading, value);
            case TEMPERATURE -> checkTemperature(zone, sensor, reading, value);
            case HUMIDITY -> checkHumidity(zone, sensor, reading, value);
            case SOIL_PH, SOIL_EC, SOIL_N, SOIL_P, SOIL_K, BATTERY_VOLTAGE -> {
                /* No agronomic targets in S1. */ }
        }
    }

    private void checkSoilMoisture(Zone zone, Sensor sensor, SensorReading reading, double value) {
        List<Tree> trees = treeRepository.findByZoneId(zone.getId());
        if (trees.isEmpty()) {
            return;
        }

        GrowthStage stage = trees.get(0).getGrowthStage();
        SoilThresholdRule rule = thresholdPolicy.getSoilMoistureThreshold(stage);

        if (rule == null) {
            return;
        }

        if (value < rule.minPercent()) {
            resolveOpenHardAlerts(zone, "SOIL_TOO_WET");
            if (!consecutive(sensor, reading, r -> plausible(sensor, r) && r.getValue() < rule.minPercent())) {
                return;
            }
            raiseAlertIfNotPresent(zone, "SOIL_TOO_DRY", "WARNING", "Độ ẩm đất " + value + " % dưới ngưỡng "
                    + rule.minPercent() + "% (giai đoạn " + stage + ") - cần tưới", reading, sensor);
        } else if (value > rule.maxPercent()) {
            resolveOpenHardAlerts(zone, "SOIL_TOO_DRY");
            if (!consecutive(sensor, reading, r -> plausible(sensor, r) && r.getValue() > rule.maxPercent())) {
                return;
            }
            raiseAlertIfNotPresent(zone, "SOIL_TOO_WET", "WARNING", "Độ ẩm đất " + value + " % vượt ngưỡng "
                    + rule.maxPercent() + "% (giai đoạn " + stage + ") - kiểm tra hệ thống thoát nước", reading,
                    sensor);
        } else {
            resolveOpenHardAlerts(zone, "SOIL_TOO_DRY");
            resolveOpenHardAlerts(zone, "SOIL_TOO_WET");
        }
    }

    private void checkTemperature(Zone zone, Sensor sensor, SensorReading reading, double value) {
        double min = thresholdPolicy.getTemperatureMin();
        double max = thresholdPolicy.getTemperatureMax();
        String type = "TEMPERATURE";
        if (value < min || value > max) {
            if (!consecutive(sensor, reading,
                    r -> plausible(sensor, r) && (r.getValue() < min || r.getValue() > max))) {
                return;
            }
            raiseAlertIfNotPresent(zone, type, "INFO",
                    "Nhiệt độ " + value + " nằm ngoài khoảng bình thường [" + min + ", " + max + "]", reading, sensor);
        } else {
            resolveOpenHardAlerts(zone, type);
        }
    }

    private void checkHumidity(Zone zone, Sensor sensor, SensorReading reading, double value) {
        double min = thresholdPolicy.getAirHumidityMin();
        double max = thresholdPolicy.getAirHumidityMax();
        String type = "AIR_HUMIDITY";
        if (value < min || value > max) {
            if (!consecutive(sensor, reading,
                    r -> plausible(sensor, r) && (r.getValue() < min || r.getValue() > max))) {
                return;
            }
            raiseAlertIfNotPresent(zone, type, "INFO",
                    "Độ ẩm không khí " + value + " nằm ngoài khoảng bình thường [" + min + ", " + max + "]", reading,
                    sensor);
        } else {
            resolveOpenHardAlerts(zone, type);
        }
    }

    private boolean plausible(Sensor sensor, SensorReading reading) {
        return thresholdPolicy.isPlausible(sensor.getType(), reading.getValue());
    }

    private boolean consecutive(Sensor sensor, SensorReading reading, Predicate<SensorReading> outOfRange) {
        int required = alertProperties.getMinConsecutiveReadings();
        if (required == 1) {
            return true;
        }
        if (sensor.getId() == null) {
            return false;
        }
        var recent = new ArrayList<>(
                readingRepository.findRecentForSensor(sensor.getId(), PageRequest.of(0, required)));
        Collections.reverse(recent); // Evaluate the chronological last N of this sensor, regardless of source.
        return recent.size() == required && recent.stream().allMatch(outOfRange);
    }

    private void raiseAlertIfNotPresent(Zone zone, String type, String severity, String message, SensorReading reading,
            Sensor sensor) {
        // check() holds the zone lock until this transaction commits.
        List<Alert> existing = alertRepository.findByZoneIdAndSourceAndTypeAndResolvedFalse(zone.getId(),
                AlertSource.HARD, type);
        if (!existing.isEmpty()) {
            return;
        }
        Alert alert = new Alert();
        alert.setZone(zone);
        alert.setType(type);
        alert.setSeverity(severity);
        alert.setSource(AlertSource.HARD);
        alert.setMessage(message);
        alert.setCreatedAt(Instant.now());
        alert.setResolved(false);
        alert.setAcquisitionEvidence(SourceEvidenceJson.reading(reading, sensor));
        alertRepository.save(alert);
        String notification = "[" + zone.getCode() + "] " + message;
        if (notificationSender.scoped()) {
            notificationSender.route(
                    new ZoneNotification(alert.getId(), zone.getId(), zone.getFarm().getId(), "HARD", notification));
        } else {
            notificationSender.send(notification);
        }
    }

    private void resolveOpenHardAlerts(Zone zone, String type) {
        List<Alert> openAlerts = alertRepository.findByZoneIdAndSourceAndTypeAndResolvedFalse(zone.getId(),
                AlertSource.HARD, type);
        if (!openAlerts.isEmpty()) {
            for (Alert alert : openAlerts) {
                alert.setResolved(true);
            }
            alertRepository.saveAll(openAlerts);
        }
    }
}
