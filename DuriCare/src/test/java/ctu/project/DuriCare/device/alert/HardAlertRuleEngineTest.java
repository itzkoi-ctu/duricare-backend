package ctu.project.DuriCare.device.alert;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ctu.project.DuriCare.device.entity.Alert;
import ctu.project.DuriCare.device.entity.Sensor;
import ctu.project.DuriCare.device.entity.SensorReading;
import ctu.project.DuriCare.device.entity.Tree;
import ctu.project.DuriCare.device.entity.Zone;
import ctu.project.DuriCare.device.enums.AlertSource;
import ctu.project.DuriCare.device.enums.GrowthStage;
import ctu.project.DuriCare.device.enums.SensorType;
import ctu.project.DuriCare.device.repository.AlertRepository;
import ctu.project.DuriCare.device.repository.TreeRepository;
import ctu.project.DuriCare.device.repository.ZoneRepository;
import java.util.Optional;
import ctu.project.DuriCare.notification.NotificationSender;

class HardAlertRuleEngineTest {
    private final TreeRepository treeRepository = mock(TreeRepository.class);
    private final AlertRepository alertRepository = mock(AlertRepository.class);
    private final NotificationSender notificationSender = mock(NotificationSender.class);
    private final ZoneRepository zoneRepository = mock(ZoneRepository.class);
    private final ThresholdPolicy thresholdPolicy = new ThresholdPolicy();

    private HardAlertRuleEngine engine;

    private Zone zone;
    private Sensor tempSensor;
    private Sensor humSensor;
    private Sensor soilSensor;

    @BeforeEach
    void setUp() {
        engine = new HardAlertRuleEngine(treeRepository, alertRepository, notificationSender, thresholdPolicy, zoneRepository);

        zone = Zone.builder().id(10L).code("ZONE-01").build();
        when(zoneRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(zone));

        tempSensor = new Sensor();
        tempSensor.setId(1L);
        tempSensor.setType(SensorType.TEMPERATURE);
        tempSensor.setZone(zone);

        humSensor = new Sensor();
        humSensor.setId(2L);
        humSensor.setType(SensorType.HUMIDITY);
        humSensor.setZone(zone);

        soilSensor = new Sensor();
        soilSensor.setId(3L);
        soilSensor.setType(SensorType.SOIL_MOISTURE);
        soilSensor.setZone(zone);
    }

    @Test
    void temperature_outOfRange_noExistingAlert_createsAlertAndSendsNotification() {
        SensorReading reading = new SensorReading();
        reading.setValue(35.0);

        when(alertRepository.findByZoneIdAndSourceAndTypeAndResolvedFalse(10L, AlertSource.HARD, "TEMPERATURE"))
                .thenReturn(List.of());

        engine.check(tempSensor, reading);

        verify(alertRepository).save(argThat(alert -> alert.getZone().getId().equals(10L)
                && "TEMPERATURE".equals(alert.getType())
                && alert.getSource() == AlertSource.HARD
                && !alert.isResolved()));
        verify(notificationSender).send(contains("[ZONE-01] Nhiệt độ 35.0"));
    }

    @Test
    void temperature_outOfRange_existingAlertExists_doesNothing() {
        SensorReading reading = new SensorReading();
        reading.setValue(35.0);

        when(alertRepository.findByZoneIdAndSourceAndTypeAndResolvedFalse(10L, AlertSource.HARD, "TEMPERATURE"))
                .thenReturn(List.of(new Alert()));

        engine.check(tempSensor, reading);

        verify(alertRepository, never()).save(any(Alert.class));
        verify(notificationSender, never()).send(anyString());
    }

    @Test
    void temperature_backInRange_resolvesExistingAlert() {
        SensorReading reading = new SensorReading();
        reading.setValue(27.0);

        Alert existingAlert = new Alert(100L, zone, "TEMPERATURE", "INFO", AlertSource.HARD, "Old alert", Instant.now(), false);
        when(alertRepository.findByZoneIdAndSourceAndTypeAndResolvedFalse(10L, AlertSource.HARD, "TEMPERATURE"))
                .thenReturn(List.of(existingAlert));

        engine.check(tempSensor, reading);

        assertTrue(existingAlert.isResolved());
        verify(alertRepository).saveAll(List.of(existingAlert));
        verify(notificationSender, never()).send(anyString());
    }

    @Test
    void soilMoisture_dryViolation_resolvesSoilTooWetAndRaisesSoilTooDry() {
        Tree tree = new Tree();
        tree.setGrowthStage(GrowthStage.RA_HOA); // 70 - 80%
        when(treeRepository.findByZoneId(10L)).thenReturn(List.of(tree));

        Alert openWetAlert = new Alert(101L, zone, "SOIL_TOO_WET", "WARNING", AlertSource.HARD, "Too wet", Instant.now(), false);
        when(alertRepository.findByZoneIdAndSourceAndTypeAndResolvedFalse(10L, AlertSource.HARD, "SOIL_TOO_WET"))
                .thenReturn(List.of(openWetAlert));
        when(alertRepository.findByZoneIdAndSourceAndTypeAndResolvedFalse(10L, AlertSource.HARD, "SOIL_TOO_DRY"))
                .thenReturn(List.of());

        SensorReading reading = new SensorReading();
        reading.setValue(60.0); // below 70

        engine.check(soilSensor, reading);

        // Flips from wet to dry: wet is resolved
        assertTrue(openWetAlert.isResolved());
        verify(alertRepository).saveAll(List.of(openWetAlert));

        // Dry is raised
        verify(alertRepository).save(argThat(alert -> "SOIL_TOO_DRY".equals(alert.getType())
                && alert.getSource() == AlertSource.HARD
                && !alert.isResolved()));
        verify(notificationSender).send(contains("60.0"));
    }

    @Test
    void soilMoisture_dryViolation_alreadyHasSoilTooDry_doesNotRaiseDuplicate() {
        Tree tree = new Tree();
        tree.setGrowthStage(GrowthStage.RA_HOA);
        when(treeRepository.findByZoneId(10L)).thenReturn(List.of(tree));

        when(alertRepository.findByZoneIdAndSourceAndTypeAndResolvedFalse(10L, AlertSource.HARD, "SOIL_TOO_WET"))
                .thenReturn(List.of());
        when(alertRepository.findByZoneIdAndSourceAndTypeAndResolvedFalse(10L, AlertSource.HARD, "SOIL_TOO_DRY"))
                .thenReturn(List.of(new Alert()));

        SensorReading reading = new SensorReading();
        reading.setValue(60.0);

        engine.check(soilSensor, reading);

        verify(alertRepository, never()).save(any(Alert.class));
        verify(notificationSender, never()).send(anyString());
    }

    @Test
    void soilMoisture_wetViolation_resolvesSoilTooDryAndRaisesSoilTooWet() {
        Tree tree = new Tree();
        tree.setGrowthStage(GrowthStage.RA_HOA);
        when(treeRepository.findByZoneId(10L)).thenReturn(List.of(tree));

        Alert openDryAlert = new Alert(102L, zone, "SOIL_TOO_DRY", "WARNING", AlertSource.HARD, "Too dry", Instant.now(), false);
        when(alertRepository.findByZoneIdAndSourceAndTypeAndResolvedFalse(10L, AlertSource.HARD, "SOIL_TOO_DRY"))
                .thenReturn(List.of(openDryAlert));
        when(alertRepository.findByZoneIdAndSourceAndTypeAndResolvedFalse(10L, AlertSource.HARD, "SOIL_TOO_WET"))
                .thenReturn(List.of());

        SensorReading reading = new SensorReading();
        reading.setValue(85.0); // above 80

        engine.check(soilSensor, reading);

        assertTrue(openDryAlert.isResolved());
        verify(alertRepository).saveAll(List.of(openDryAlert));
        verify(alertRepository).save(argThat(alert -> "SOIL_TOO_WET".equals(alert.getType())
                && alert.getSource() == AlertSource.HARD
                && !alert.isResolved()));
        verify(notificationSender).send(contains("85.0"));
    }

    @Test
    void soilMoisture_backInRange_resolvesBothDryAndWetAlerts() {
        Tree tree = new Tree();
        tree.setGrowthStage(GrowthStage.RA_HOA);
        when(treeRepository.findByZoneId(10L)).thenReturn(List.of(tree));

        Alert openDryAlert = new Alert(103L, zone, "SOIL_TOO_DRY", "WARNING", AlertSource.HARD, "Too dry", Instant.now(), false);
        Alert openWetAlert = new Alert(104L, zone, "SOIL_TOO_WET", "WARNING", AlertSource.HARD, "Too wet", Instant.now(), false);
        when(alertRepository.findByZoneIdAndSourceAndTypeAndResolvedFalse(10L, AlertSource.HARD, "SOIL_TOO_DRY"))
                .thenReturn(List.of(openDryAlert));
        when(alertRepository.findByZoneIdAndSourceAndTypeAndResolvedFalse(10L, AlertSource.HARD, "SOIL_TOO_WET"))
                .thenReturn(List.of(openWetAlert));

        SensorReading reading = new SensorReading();
        reading.setValue(75.0); // within [70, 80]

        engine.check(soilSensor, reading);

        assertTrue(openDryAlert.isResolved());
        assertTrue(openWetAlert.isResolved());
        verify(alertRepository).saveAll(List.of(openDryAlert));
        verify(alertRepository).saveAll(List.of(openWetAlert));
        verify(alertRepository, never()).save(any(Alert.class));
        verify(notificationSender, never()).send(anyString());
    }

    @Test
    void humidity_outOfRangeAndInRange() {
        // Out of range (95.0 > 85.0)
        when(alertRepository.findByZoneIdAndSourceAndTypeAndResolvedFalse(10L, AlertSource.HARD, "AIR_HUMIDITY"))
                .thenReturn(List.of());

        SensorReading highReading = new SensorReading();
        highReading.setValue(95.0);
        engine.check(humSensor, highReading);

        verify(alertRepository).save(argThat(alert -> "AIR_HUMIDITY".equals(alert.getType())));
        verify(notificationSender).send(contains("[ZONE-01] Độ ẩm không khí 95.0"));

        // Back in range (80.0 in [75, 85])
        Alert openAlert = new Alert(105L, zone, "AIR_HUMIDITY", "INFO", AlertSource.HARD, "High hum", Instant.now(), false);
        when(alertRepository.findByZoneIdAndSourceAndTypeAndResolvedFalse(10L, AlertSource.HARD, "AIR_HUMIDITY"))
                .thenReturn(List.of(openAlert));

        SensorReading normalReading = new SensorReading();
        normalReading.setValue(80.0);
        engine.check(humSensor, normalReading);

        assertTrue(openAlert.isResolved());
        verify(alertRepository).saveAll(List.of(openAlert));
    }

    @Test
    void sensorFault_readingOutsidePlausibleRange_raisesSensorFaultAndDoesNotRaiseThresholdAlert() {
        SensorReading reading = new SensorReading();
        reading.setValue(75.0); // Outside plausible range [5.0, 50.0]

        when(alertRepository.findByZoneIdAndSourceAndTypeAndResolvedFalse(10L, AlertSource.HARD, "SENSOR_FAULT"))
                .thenReturn(List.of());

        engine.check(tempSensor, reading);

        // Verifies SENSOR_FAULT (WARNING) is saved
        verify(alertRepository).save(argThat(alert -> alert.getZone().getId().equals(10L)
                && "SENSOR_FAULT".equals(alert.getType())
                && "WARNING".equals(alert.getSeverity())
                && alert.getSource() == AlertSource.HARD
                && !alert.isResolved()));
        verify(notificationSender).send(contains("Cảm biến TEMPERATURE ghi nhận giá trị không hợp lệ: 75.0"));

        // Verifies no TEMPERATURE threshold alert is created
        verify(alertRepository, never()).save(argThat(alert -> "TEMPERATURE".equals(alert.getType())));
    }

    @Test
    void sensorFault_duplicateImplausibleReading_doesNotRaiseDuplicateAlert() {
        SensorReading reading = new SensorReading();
        reading.setValue(-10.0); // Outside plausible soil range [0.0, 100.0]

        when(alertRepository.findByZoneIdAndSourceAndTypeAndResolvedFalse(10L, AlertSource.HARD, "SENSOR_FAULT"))
                .thenReturn(List.of(new Alert()));

        engine.check(soilSensor, reading);

        verify(alertRepository, never()).save(any(Alert.class));
        verify(notificationSender, never()).send(anyString());
    }

    @Test
    void sensorFault_readingBackInPlausibleRange_autoResolvesSensorFaultAndEvaluatesThreshold() {
        SensorReading reading = new SensorReading();
        reading.setValue(35.0); // Plausible [5..50], but above threshold 30.0

        Alert openFault = new Alert(200L, zone, "SENSOR_FAULT", "WARNING", AlertSource.HARD, "Faulty sensor", Instant.now(), false);
        when(alertRepository.findByZoneIdAndSourceAndTypeAndResolvedFalse(10L, AlertSource.HARD, "SENSOR_FAULT"))
                .thenReturn(List.of(openFault));
        when(alertRepository.findByZoneIdAndSourceAndTypeAndResolvedFalse(10L, AlertSource.HARD, "TEMPERATURE"))
                .thenReturn(List.of());

        engine.check(tempSensor, reading);

        // Auto-resolves SENSOR_FAULT
        assertTrue(openFault.isResolved());
        verify(alertRepository).saveAll(List.of(openFault));

        // And raises normal threshold alert
        verify(alertRepository).save(argThat(alert -> "TEMPERATURE".equals(alert.getType())
                && alert.getSource() == AlertSource.HARD
                && !alert.isResolved()));
    }
}
