package ctu.project.duricare.alerting;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import ctu.project.duricare.alerting.config.AlertProperties;
import ctu.project.duricare.alerting.entity.Alert;
import ctu.project.duricare.alerting.entity.AlertSource;
import ctu.project.duricare.alerting.repository.AlertRepository;
import ctu.project.duricare.alerting.service.HardAlertRuleEngine;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.entity.Tree;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.farm.repository.TreeRepository;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.notification.service.NotificationSender;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.policy.ThresholdPolicy;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.argThat;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class HardAlertRuleEngineTest {
    @ParameterizedTest
    @CsvSource({"SOIL_PH,9,15", "SOIL_EC,122.5,-1", "SOIL_N,155,-1", "SOIL_P,143,-1", "SOIL_K,381,-1",
            "BATTERY_VOLTAGE,4.191,61"})
    void chemistryHasNoAgronomicAlertAndSensorFaultIsDeduplicated(SensorType type, double valid, double invalid) {
        var sensor = new Sensor();
        sensor.setId(99L);
        sensor.setZone(zone);
        sensor.setType(type);
        var reading = new SensorReading();
        reading.setSensor(sensor);
        reading.setValue(valid);
        reading.setRecordAt(Instant.now());
        engine.check(sensor, reading);
        verify(alertRepository, never()).save(any());
        verifyNoInteractions(treeRepository);
        reading.setValue(invalid);
        engine.check(sensor, reading);
        var open = new Alert();
        open.setType("SENSOR_FAULT");
        when(alertRepository.findByZoneIdAndSourceAndTypeAndResolvedFalse(zone.getId(), AlertSource.HARD,
                "SENSOR_FAULT")).thenReturn(List.of(open));
        engine.check(sensor, reading);
        verify(alertRepository, times(1)).save(argThat(a -> "SENSOR_FAULT".equals(a.getType())));
        verify(notificationSender, times(1)).send(anyString());
    }

    @Test
    void chemistryPlausibilityConfigurationOverridesDefaultsAndRejectsNonFiniteValues() {
        ReflectionTestUtils.setField(thresholdPolicy, "phMax", 10.0);
        ReflectionTestUtils.setField(thresholdPolicy, "ecMax", 200.0);
        ReflectionTestUtils.setField(thresholdPolicy, "batteryMin", 2.0);
        Assertions.assertThat(thresholdPolicy.isPlausible(SensorType.SOIL_PH, 11.0)).isFalse();
        Assertions.assertThat(thresholdPolicy.isPlausible(SensorType.SOIL_EC, 201.0)).isFalse();
        Assertions.assertThat(thresholdPolicy.isPlausible(SensorType.BATTERY_VOLTAGE, 1.0)).isFalse();
        for (var type : SensorType.values()) {
            Assertions.assertThat(thresholdPolicy.isPlausible(type, Double.POSITIVE_INFINITY)).isFalse();
            Assertions.assertThat(thresholdPolicy.isPlausible(type, Double.NaN)).isFalse();
        }
    }

    private final TreeRepository treeRepository = mock(TreeRepository.class);
    private final AlertRepository alertRepository = mock(AlertRepository.class);
    private final NotificationSender notificationSender = mock(NotificationSender.class);
    private final ZoneRepository zoneRepository = mock(ZoneRepository.class);
    private final ThresholdPolicy thresholdPolicy = new ThresholdPolicy();

    private final SensorReadingRepository readingRepository = mock(SensorReadingRepository.class);
    private final AlertProperties alertProperties = new AlertProperties();
    private HardAlertRuleEngine engine;

    private Zone zone;
    private Sensor tempSensor;
    private Sensor humSensor;
    private Sensor soilSensor;

    @BeforeEach
    void setUp() {
        engine = new HardAlertRuleEngine(treeRepository, alertRepository, notificationSender, thresholdPolicy,
                zoneRepository, readingRepository, alertProperties);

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
    void n2SingleViolationDoesNotRaiseAndTwoConsecutiveViolationsRaiseForEitherSource() {
        alertProperties.setMinConsecutiveReadings(2);
        for (String source : new String[]{null, "IOTLAB"}) {
            reset(alertRepository, notificationSender);
            var first = new SensorReading();
            first.setId(1L);
            first.setRecordAt(Instant.parse("2026-10-16T00:00:00Z"));
            first.setValue(35.0);
            first.setSource(source);
            when(readingRepository.findRecentForSensor(eq(1L), any())).thenReturn(List.of(first));
            engine.check(tempSensor, first);
            verify(alertRepository, never()).save(any());
            verifyNoInteractions(notificationSender);
            var second = new SensorReading();
            second.setId(2L);
            second.setRecordAt(first.getRecordAt().plusSeconds(1015));
            second.setValue(36.0);
            second.setSource(source);
            when(readingRepository.findRecentForSensor(eq(1L), any())).thenReturn(List.of(second, first));
            engine.check(tempSensor, second);
            verify(alertRepository, times(1)).save(argThat(a -> a.getType().equals("TEMPERATURE")));
            verify(notificationSender, times(1)).send(anyString());
        }
    }

    @Test
    void n2NormalReadingBreaksStreakAndStillResolvesImmediately() {
        alertProperties.setMinConsecutiveReadings(2);
        var out = new SensorReading();
        out.setId(3L);
        out.setRecordAt(Instant.now());
        out.setValue(35.0);
        var normal = new SensorReading();
        normal.setValue(27.0);
        when(readingRepository.findRecentForSensor(any(), any())).thenReturn(List.of(out, normal));
        engine.check(tempSensor, out);
        verify(alertRepository, never()).save(any());
        var open = new Alert();
        when(alertRepository.findByZoneIdAndSourceAndTypeAndResolvedFalse(10L, AlertSource.HARD, "TEMPERATURE"))
                .thenReturn(List.of(open));
        engine.check(tempSensor, normal);
        assertTrue(open.isResolved());
    }

    @Test
    void n1DefaultPreservesImmediateMqttBehaviorWithoutHistoryQuery() {
        var reading = new SensorReading();
        reading.setValue(35.0);
        engine.check(tempSensor, reading);
        verify(alertRepository).save(any());
        verify(notificationSender).send(anyString());
        verifyNoInteractions(readingRepository);
    }

    @Test
    void temperature_outOfRange_noExistingAlert_createsAlertAndSendsNotification() {
        SensorReading reading = new SensorReading();
        reading.setValue(35.0);

        when(alertRepository.findByZoneIdAndSourceAndTypeAndResolvedFalse(10L, AlertSource.HARD, "TEMPERATURE"))
                .thenReturn(List.of());

        engine.check(tempSensor, reading);

        verify(alertRepository)
                .save(argThat(alert -> alert.getZone().getId().equals(10L) && "TEMPERATURE".equals(alert.getType())
                        && alert.getSource() == AlertSource.HARD && !alert.isResolved()));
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

        Alert existingAlert = new Alert(100L, zone, "TEMPERATURE", "INFO", AlertSource.HARD, "Old alert", Instant.now(),
                false);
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

        Alert openWetAlert = new Alert(101L, zone, "SOIL_TOO_WET", "WARNING", AlertSource.HARD, "Too wet",
                Instant.now(), false);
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
                && alert.getSource() == AlertSource.HARD && !alert.isResolved()));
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

        Alert openDryAlert = new Alert(102L, zone, "SOIL_TOO_DRY", "WARNING", AlertSource.HARD, "Too dry",
                Instant.now(), false);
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
                && alert.getSource() == AlertSource.HARD && !alert.isResolved()));
        verify(notificationSender).send(contains("85.0"));
    }

    @Test
    void soilMoisture_backInRange_resolvesBothDryAndWetAlerts() {
        Tree tree = new Tree();
        tree.setGrowthStage(GrowthStage.RA_HOA);
        when(treeRepository.findByZoneId(10L)).thenReturn(List.of(tree));

        Alert openDryAlert = new Alert(103L, zone, "SOIL_TOO_DRY", "WARNING", AlertSource.HARD, "Too dry",
                Instant.now(), false);
        Alert openWetAlert = new Alert(104L, zone, "SOIL_TOO_WET", "WARNING", AlertSource.HARD, "Too wet",
                Instant.now(), false);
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
        Alert openAlert = new Alert(105L, zone, "AIR_HUMIDITY", "INFO", AlertSource.HARD, "High hum", Instant.now(),
                false);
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
                && "SENSOR_FAULT".equals(alert.getType()) && "WARNING".equals(alert.getSeverity())
                && alert.getSource() == AlertSource.HARD && !alert.isResolved()));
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

        Alert openFault = new Alert(200L, zone, "SENSOR_FAULT", "WARNING", AlertSource.HARD, "Faulty sensor",
                Instant.now(), false);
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
                && alert.getSource() == AlertSource.HARD && !alert.isResolved()));
    }

    @Test
    void scopedModeRoutesTypedPersistedAlertAndNeverBroadcasts() {
        zone.setFarm(Farm.builder().id(1L).build());
        when(notificationSender.scoped()).thenReturn(true);
        when(alertRepository.save(any(Alert.class))).thenAnswer(call -> {
            Alert saved = call.getArgument(0);
            saved.setId(201L);
            return saved;
        });
        var reading = new SensorReading();
        reading.setValue(35.0);
        engine.check(tempSensor, reading);
        verify(notificationSender).route(argThat(event -> event.alertId() == 201L && event.zoneId() == 10L
                && event.farmId() == 1L && event.kind().equals("HARD")));
        verify(notificationSender, never()).send(anyString());
    }
}
