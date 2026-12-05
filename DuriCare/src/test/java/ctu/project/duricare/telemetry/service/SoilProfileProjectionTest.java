package ctu.project.duricare.telemetry.service;

import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.Test;

import ctu.project.duricare.telemetry.dto.MetricStatus;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.policy.ThresholdPolicy;

import static org.assertj.core.api.Assertions.assertThat;

class SoilProfileProjectionTest {
    private static final Instant NOW = Instant.parse("2026-12-05T00:00:00Z");
    private final ThresholdPolicy policy = new ThresholdPolicy();

    private Sensor sensor(SensorType type, String unit) {
        Sensor sensor = new Sensor();
        sensor.setId(1L);
        sensor.setType(type);
        sensor.setUnit(unit);
        return sensor;
    }

    private SensorReading reading(Sensor sensor, Instant at, double value) {
        SensorReading reading = new SensorReading();
        reading.setSensor(sensor);
        reading.setRecordAt(at);
        reading.setValue(value);
        reading.setSource("TEST");
        return reading;
    }

    @Test
    void batchWithoutChemistryHasNoSoilProfile() {
        Sensor moisture = sensor(SensorType.SOIL_MOISTURE, "%");
        assertThat(
                SoilProfileProjection.fromBatch(Map.of(SensorType.SOIL_MOISTURE, moisture), Map.of(), NOW, 60, policy))
                .isNull();
    }

    @Test
    void missingReadingKeepsNullValueAndNoSignal() {
        Sensor ph = sensor(SensorType.SOIL_PH, "NONE");
        var result = SoilProfileProjection.fromBatch(Map.of(SensorType.SOIL_PH, ph), Map.of(), NOW, 60, policy);
        assertThat(result.ph().value()).isNull();
        assertThat(result.ph().unit()).isNull();
        assertThat(result.ph().status()).isEqualTo(MetricStatus.NO_SIGNAL);
        assertThat(result.n().unit()).isEqualTo("mg/kg");
    }

    @Test
    void freshPlausibleReadingRetainsValueTimeAndSource() {
        Sensor ph = sensor(SensorType.SOIL_PH, "NONE");
        var result = SoilProfileProjection.metric(ph, reading(ph, NOW, 6.5), null, NOW, 60, policy);
        assertThat(result.value()).isEqualTo(6.5);
        assertThat(result.recordedAt()).isEqualTo(NOW);
        assertThat(result.source()).isEqualTo("TEST");
        assertThat(result.status()).isEqualTo(MetricStatus.NO_TARGET);
    }

    @Test
    void staleAndFutureReadingsRemainNoSignal() {
        Sensor ph = sensor(SensorType.SOIL_PH, null);
        for (Instant at : new Instant[]{NOW.minusSeconds(3601), NOW.plusSeconds(1)}) {
            assertThat(SoilProfileProjection.metric(ph, reading(ph, at, 6), null, NOW, 60, policy).status())
                    .isEqualTo(MetricStatus.NO_SIGNAL);
        }
    }

    @Test
    void implausibleFreshValueRemainsSensorError() {
        Sensor ph = sensor(SensorType.SOIL_PH, null);
        assertThat(SoilProfileProjection.metric(ph, reading(ph, NOW, 15), null, NOW, 60, policy).status())
                .isEqualTo(MetricStatus.SENSOR_ERROR);
    }

    @Test
    void configuredUnitStillOverridesFallback() {
        Sensor nitrogen = sensor(SensorType.SOIL_N, "TEST-unit");
        var result = SoilProfileProjection.metric(nitrogen, reading(nitrogen, NOW, 12), "mg/kg", NOW, 60, policy);
        assertThat(result.unit()).isEqualTo("TEST-unit");
        assertThat(result.value()).isEqualTo(12);
    }
    @Test
    void ecFallbackKeepsTheOriginalMicroSiemensUnitAndUtf8Bytes() {
        Sensor ph = sensor(SensorType.SOIL_PH, null);
        var response = SoilProfileProjection.fromBatch(Map.of(SensorType.SOIL_PH, ph), Map.of(), NOW, 60, policy);
        assertThat(response.ec().unit()).isEqualTo("\u00b5S/cm");
        assertThat(java.util.HexFormat.of()
                .formatHex(response.ec().unit().getBytes(java.nio.charset.StandardCharsets.UTF_8)))
                .isEqualTo("c2b5532f636d");
    }

    @Test
    void serviceAndBatchExposeTheSameEcFallbackWithoutFabricatingReadings() {
        var users = org.mockito.Mockito.mock(ctu.project.duricare.identity.security.CurrentUserContext.class);
        var readings = org.mockito.Mockito
                .mock(ctu.project.duricare.telemetry.repository.SensorReadingRepository.class);
        var service = new SoilProfileService(users, readings, policy,
                java.time.Clock.fixed(NOW, java.time.ZoneOffset.UTC));
        org.mockito.Mockito.when(readings.findLatestForZoneTypes("TEST-EC", SoilProfileService.TYPES))
                .thenReturn(java.util.List.of());
        org.mockito.Mockito.when(readings.findHistoryForZoneTypes("TEST-EC", SoilProfileService.TYPES,
                NOW.minus(java.time.Duration.ofDays(7)), NOW)).thenReturn(java.util.List.of());
        var profile = service.getSoilProfile("TEST-EC");
        assertThat(profile.ec().latest().unit()).isEqualTo("\u00b5S/cm");
        assertThat(profile.ec().latest().value()).isNull();
        assertThat(profile.ec().sevenDays().points()).isZero();
        org.mockito.Mockito.verify(users).assertZoneAccess("TEST-EC");
    }
}
