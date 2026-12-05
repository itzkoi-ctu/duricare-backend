package ctu.project.duricare.telemetry.mqtt;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;

import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.policy.ThresholdPolicy;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;
import ctu.project.duricare.telemetry.service.SoilProfileService;
import ctu.project.duricare.telemetry.source.service.SourceEvidenceJson;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MqttSoilConsumerTest {
    @Test
    void mixedSourceStatisticsStayInclusiveAndRetainSyntheticAndUnknownUnitWarnings() {
        var sensor = new Sensor();
        sensor.setId(10L);
        sensor.setType(SensorType.SOIL_N);
        sensor.setUnit("mg/kg");
        var a = row(sensor, 10, "SYNTHETIC_TEST");
        var b = row(sensor, 30, "UNSPECIFIED");
        b.setObservedUnit(null);
        var readings = mock(SensorReadingRepository.class);
        when(readings.findLatestForZoneTypes(anyString(), any())).thenReturn(List.of(b));
        when(readings.findHistoryForZoneTypes(anyString(), any(), any(), any())).thenReturn(List.of(a, b));
        var users = mock(CurrentUserContext.class);
        var service = new SoilProfileService(users, readings, mock(ThresholdPolicy.class),
                Clock.fixed(Instant.parse("2026-12-05T12:00:00Z"), ZoneOffset.UTC));
        var result = service.getSoilProfile("TEST-A");
        assertThat(result.n().sevenDays().points()).isEqualTo(2);
        assertThat(result.n().sevenDays().mean()).isEqualTo(20);
        assertThat(result.n().sevenDays().dataBases()).containsExactly("SYNTHETIC_TEST", "UNSPECIFIED");
        assertThat(result.n().sevenDays().containsSynthetic()).isTrue();
        assertThat(result.n().sevenDays().unitAssurance()).isEqualTo("UNVERIFIED");
        assertThat(result.n().latest().dataBasis()).isEqualTo("UNSPECIFIED");
        verify(users).assertZoneAccess("TEST-A");
    }

    @Test
    void technicalAlertEvidenceFreezesAcquisitionBasis() {
        var sensor = new Sensor();
        sensor.setId(10L);
        sensor.setType(SensorType.SOIL_N);
        sensor.setUnit("mg/kg");
        var reading = row(sensor, -1, "SYNTHETIC_TEST");
        assertThat(SourceEvidenceJson.reading(reading, sensor)).contains("SYNTHETIC_TEST", "TRIGGER_ONLY");
    }

    private SensorReading row(Sensor sensor, double value, String basis) {
        var r = new SensorReading();
        r.setId((long) value + 100);
        r.setSensor(sensor);
        r.setValue(value);
        r.setDataBasis(basis);
        r.setIdentityVersion((short) 1);
        r.setObservedUnit("mg/kg");
        r.setRecordAt(Instant.parse("2026-12-05T11:00:00Z"));
        return r;
    }

    @Test
    void historicalEcUnitAgreementDoesNotClaimCanonicalUnitsOrConvertValues() {
        var sensor = new Sensor();
        sensor.setId(10L);
        sensor.setType(SensorType.SOIL_EC);
        sensor.setUnit("mS/cm");
        var r = row(sensor, 3.5, "UNSPECIFIED");
        r.setObservedUnit("mS/cm");
        var readings = mock(SensorReadingRepository.class);
        when(readings.findLatestForZoneTypes(anyString(), any())).thenReturn(List.of(r));
        when(readings.findHistoryForZoneTypes(anyString(), any(), any(), any())).thenReturn(List.of(r));
        var service = new SoilProfileService(mock(CurrentUserContext.class), readings, mock(ThresholdPolicy.class),
                Clock.fixed(Instant.parse("2026-12-05T12:00:00Z"), ZoneOffset.UTC));
        var result = service.getSoilProfile("TEST-A").ec().sevenDays();
        assertThat(result.unitAssurance()).isEqualTo("VERIFIED_UNIFORM");
        assertThat(result.mean()).isEqualTo(3.5);
        assertThat(result.points()).isEqualTo(1);
    }
}
