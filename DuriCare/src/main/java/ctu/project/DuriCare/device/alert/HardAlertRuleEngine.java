package ctu.project.DuriCare.device.alert;

import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;

import ctu.project.DuriCare.device.entity.Alert;
import ctu.project.DuriCare.device.entity.Sensor;
import ctu.project.DuriCare.device.entity.SensorReading;
import ctu.project.DuriCare.device.entity.Tree;
import ctu.project.DuriCare.device.entity.Zone;
import ctu.project.DuriCare.device.enums.AlertSource;
import ctu.project.DuriCare.device.enums.GrowthStage;
import ctu.project.DuriCare.device.repository.AlertRepository;
import ctu.project.DuriCare.device.repository.TreeRepository;
import ctu.project.DuriCare.notification.NotificationSender;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class HardAlertRuleEngine {
    private final TreeRepository treeRepository;
    private final AlertRepository alertRepository;
    private final NotificationSender notificationSender;

    private static final double TEMP_MIN = 24, TEMP_MAX = 30;
    private static final double AIR_HUM_MIN = 75, AIR_HUM_MAX = 85;

    public void check(Sensor sensor, SensorReading reading) {
        Zone zone = sensor.getZone();
        double value = reading.getValue();

        switch (sensor.getType()) {
            case SOIL_MOISTURE -> checkSoilMoisture(zone, value);
            case TEMPERATURE -> checkRange(zone, "TEMPERATURE", value, TEMP_MIN, TEMP_MAX, "Nhiệt độ");
            case HUMIDITY -> checkRange(zone, "AIR_HUMIDITY", value, AIR_HUM_MIN, AIR_HUM_MAX, "Độ ẩm không khí");
        }
    }

    private void checkSoilMoisture(Zone zone, double value) {
        List<Tree> trees = treeRepository.findByZoneId(zone.getId());
        if (trees.isEmpty())
            return;

        GrowthStage stage = trees.get(0).getGrowthStage();
        SoilThresholdRule rule = SoilThresholdTable.get(stage);

        if (rule == null)
            return;

        if (value < rule.minPercent()) {
            raiseAlert(zone, "SOIL_TOO_DRY", "WARNING", "Độ ẩm đất " + value + " % dưới ngưỡng " + rule.minPercent()
                    + "% (giai đoạn " + stage + ") - cần tưới");
        }
        if (value > rule.maxPercent()) {
            raiseAlert(zone, "SOIL_TOO_WET", "WARNING", "Độ ẩm đất " + value + " % vượt ngưỡng " + rule.maxPercent()
                    + "% (giai đoạn " + stage + ") - kiểm tra hệ thống thoát nước");
        }

    }

    private void checkRange(Zone zone, String type, double value, double min, double max, String label) {
        if (value < min || value > max) {
            raiseAlert(zone, type, "INFO",
                    label + " " + value + " nằm ngoài khoảng bình thường [" + min + ", " + max + "]");
        }
    }

    private void raiseAlert(Zone zone, String type, String severity, String message) {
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
}
