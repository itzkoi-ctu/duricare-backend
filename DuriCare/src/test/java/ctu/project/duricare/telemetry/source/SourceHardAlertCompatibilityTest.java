package ctu.project.duricare.telemetry.source;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

import ctu.project.duricare.alerting.config.AlertProperties;
import ctu.project.duricare.alerting.entity.Alert;
import ctu.project.duricare.alerting.entity.AlertSource;
import ctu.project.duricare.alerting.repository.AlertRepository;
import ctu.project.duricare.alerting.service.HardAlertRuleEngine;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.startsWith;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Exact mixed-source examples from T26/T27/T30; notification is always mocked.
 */
class SourceHardAlertCompatibilityTest {
    final TreeRepository trees = mock(TreeRepository.class);
    final AlertRepository alerts = mock(AlertRepository.class);
    final NotificationSender notifications = mock(NotificationSender.class);
    final ZoneRepository zones = mock(ZoneRepository.class);
    final SensorReadingRepository readings = mock(SensorReadingRepository.class);
    final AlertProperties properties = new AlertProperties();
    final Zone zone = Zone.builder().id(1L).code("TEST-A").build();
    final Sensor sensor = new Sensor();
    HardAlertRuleEngine engine;

    @BeforeEach
    void fixture() {
        sensor.setId(1L);
        sensor.setZone(zone);
        sensor.setType(SensorType.SOIL_MOISTURE);
        var tree = new Tree();
        tree.setGrowthStage(GrowthStage.DAU_TRAI);
        when(trees.findByZoneId(1L)).thenReturn(List.of(tree));
        when(zones.findByIdForUpdate(1L)).thenReturn(Optional.of(zone));
        engine = new HardAlertRuleEngine(trees, alerts, notifications, new ThresholdPolicy(), zones, readings,
                properties);
    }

    SensorReading row(long id, double value, String source, Instant time) {
        var r = new SensorReading();
        r.setId(id);
        r.setSensor(sensor);
        r.setValue(value);
        r.setSource(source);
        r.setRecordAt(time);
        if (source != null) {
            r.setSourceStreamId(10L);
            r.setSourceAssignmentId(20L);
        }
        return r;
    }

    @Test
    void n1MixedSourceNormalRecoversAndStoredTriggerMatchesPersistedZone() {
        var dry = row(1, 20, "IOTLAB", Instant.parse("2026-01-01T00:00:00Z"));
        engine.check(sensor, dry);
        var captured = ArgumentCaptor.forClass(Alert.class);
        verify(alerts).save(captured.capture());
        var json = new ObjectMapper().readTree(captured.getValue().getAcquisitionEvidence());
        assertThat(json.path("trigger").path("readingId").asLong()).isEqualTo(1);
        assertThat(json.path("trigger").path("zoneCode").asText()).isEqualTo("TEST-A");
        assertThat(json.path("trigger").path("streamId").asLong()).isEqualTo(10);
        assertThat(json.path("evidenceScope").asText()).isEqualTo("TRIGGER_ONLY");
        when(alerts.findByZoneIdAndSourceAndTypeAndResolvedFalse(1L, AlertSource.HARD, "SOIL_TOO_DRY"))
                .thenReturn(List.of(captured.getValue()));
        engine.check(sensor, row(2, 50, null, dry.getRecordAt().plusSeconds(1)));
        assertThat(captured.getValue().isResolved()).isTrue();
        verify(notifications, times(1)).send(startsWith("[TEST-A]"));
        verifyNoInteractions(readings);
    }

    @Test
    void n2TwentyFiftyTwentyFiveRemainsSharedAndDoesNotCreateDryAlert() {
        properties.setMinConsecutiveReadings(2);
        var at = Instant.parse("2026-01-01T00:00:00Z");
        var first = row(1, 20, "IOTLAB", at);
        var normal = row(2, 50, null, at.plusSeconds(1));
        var last = row(3, 25, "IOTLAB", at.plusSeconds(2));
        when(readings.findRecentForSensor(eq(1L), any())).thenReturn(List.of(first));
        engine.check(sensor, first);
        engine.check(sensor, normal);
        when(readings.findRecentForSensor(eq(1L), any())).thenReturn(List.of(last, normal));
        engine.check(sensor, last);
        verify(alerts, never()).save(any());
        verifyNoInteractions(notifications);
    }

    @Test
    void delayedViolationPreservesN1EventAndN2RecentSetBehavior() {
        var at = Instant.parse("2026-01-01T00:00:00Z");
        var delayed = row(1, 20, "IOTLAB", at);
        engine.check(sensor, delayed);
        verify(alerts).save(any());
        reset(alerts, notifications);
        properties.setMinConsecutiveReadings(2);
        when(readings.findRecentForSensor(eq(1L), any()))
                .thenReturn(List.of(row(3, 55, null, at.plusSeconds(2)), row(2, 50, null, at.plusSeconds(1))));
        engine.check(sensor, delayed);
        verify(alerts, never()).save(any());
        verifyNoInteractions(notifications);
    }
}
