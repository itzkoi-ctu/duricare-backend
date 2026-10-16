package ctu.project.DuriCare.device.alert;

import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.DuriCare.device.entity.Alert;
import ctu.project.DuriCare.device.entity.Sensor;
import ctu.project.DuriCare.device.entity.SensorReading;
import ctu.project.DuriCare.device.entity.Tree;
import ctu.project.DuriCare.device.entity.Zone;
import ctu.project.DuriCare.device.enums.AlertSource;
import ctu.project.DuriCare.device.enums.GrowthStage;
import ctu.project.DuriCare.device.repository.AlertRepository;
import ctu.project.DuriCare.device.repository.TreeRepository;
import ctu.project.DuriCare.device.repository.ZoneRepository;
import ctu.project.DuriCare.notification.NotificationSender;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class HardAlertRuleEngine {
    private final TreeRepository treeRepository;
    private final AlertRepository alertRepository;
    private final NotificationSender notificationSender;
    private final ThresholdPolicy thresholdPolicy;
    private final ZoneRepository zoneRepository;

    public void check(Sensor sensor, SensorReading reading) {
        if (reading != null && "IOTLAB".equals(reading.getSource())) return;
        if (sensor == null || reading == null || sensor.getZone() == null) {
            return;
        }

        // Serialize the existence check, insert and recovery for this zone across workers.
        // Lock the parent row: locking alert rows alone cannot protect an empty result.
        Zone zone = zoneRepository.findByIdForUpdate(sensor.getZone().getId())
                .orElseThrow(() -> new IllegalStateException("Sensor zone no longer exists"));
        Double value = reading.getValue();

        if (sensor.getType() == null || !thresholdPolicy.isPlausible(sensor.getType(), value)) {
            raiseAlertIfNotPresent(zone, "SENSOR_FAULT", "WARNING",
                    "Cảm biến " + (sensor.getType() != null ? sensor.getType() : "UNKNOWN")
                            + " ghi nhận giá trị không hợp lệ: " + value);
            return;
        }

        resolveOpenHardAlerts(zone, "SENSOR_FAULT");

        switch (sensor.getType()) {
            case SOIL_MOISTURE -> checkSoilMoisture(zone, value);
            case TEMPERATURE -> checkTemperature(zone, value);
            case HUMIDITY -> checkHumidity(zone, value);
        }
    }

    private void checkSoilMoisture(Zone zone, double value) {
        List<Tree> trees = treeRepository.findByZoneId(zone.getId());
        if (trees.isEmpty())
            return;

        GrowthStage stage = trees.get(0).getGrowthStage();
        SoilThresholdRule rule = thresholdPolicy.getSoilMoistureThreshold(stage);

        if (rule == null)
            return;

        if (value < rule.minPercent()) {
            resolveOpenHardAlerts(zone, "SOIL_TOO_WET");
            raiseAlertIfNotPresent(zone, "SOIL_TOO_DRY", "WARNING",
                    "Độ ẩm đất " + value + " % dưới ngưỡng " + rule.minPercent()
                            + "% (giai đoạn " + stage + ") - cần tưới");
        } else if (value > rule.maxPercent()) {
            resolveOpenHardAlerts(zone, "SOIL_TOO_DRY");
            raiseAlertIfNotPresent(zone, "SOIL_TOO_WET", "WARNING",
                    "Độ ẩm đất " + value + " % vượt ngưỡng " + rule.maxPercent()
                            + "% (giai đoạn " + stage + ") - kiểm tra hệ thống thoát nước");
        } else {
            resolveOpenHardAlerts(zone, "SOIL_TOO_DRY");
            resolveOpenHardAlerts(zone, "SOIL_TOO_WET");
        }
    }

    private void checkTemperature(Zone zone, double value) {
        double min = thresholdPolicy.getTemperatureMin();
        double max = thresholdPolicy.getTemperatureMax();
        String type = "TEMPERATURE";
        if (value < min || value > max) {
            raiseAlertIfNotPresent(zone, type, "INFO",
                    "Nhiệt độ " + value + " nằm ngoài khoảng bình thường [" + min + ", " + max + "]");
        } else {
            resolveOpenHardAlerts(zone, type);
        }
    }

    private void checkHumidity(Zone zone, double value) {
        double min = thresholdPolicy.getAirHumidityMin();
        double max = thresholdPolicy.getAirHumidityMax();
        String type = "AIR_HUMIDITY";
        if (value < min || value > max) {
            raiseAlertIfNotPresent(zone, type, "INFO",
                    "Độ ẩm không khí " + value + " nằm ngoài khoảng bình thường [" + min + ", " + max + "]");
        } else {
            resolveOpenHardAlerts(zone, type);
        }
    }

    private void raiseAlertIfNotPresent(Zone zone, String type, String severity, String message) {
        // check() holds the zone lock until this transaction commits.
        List<Alert> existing = alertRepository.findByZoneIdAndSourceAndTypeAndResolvedFalse(
                zone.getId(), AlertSource.HARD, type);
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
        alertRepository.save(alert);
        notificationSender.send("[" + zone.getCode() + "] " + message);
    }

    private void resolveOpenHardAlerts(Zone zone, String type) {
        List<Alert> openAlerts = alertRepository.findByZoneIdAndSourceAndTypeAndResolvedFalse(
                zone.getId(), AlertSource.HARD, type);
        if (!openAlerts.isEmpty()) {
            for (Alert alert : openAlerts) {
                alert.setResolved(true);
            }
            alertRepository.saveAll(openAlerts);
        }
    }
}
