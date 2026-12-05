package ctu.project.duricare.telemetry.iotlab;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import ctu.project.duricare.alerting.service.HardAlertRuleEngine;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabStreamMapping;
import ctu.project.duricare.telemetry.iotlab.service.IotLabAlertService;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;

import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.NOW;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.mapping;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.properties;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class IotLabAlertServiceTest {
    final IotLabProperties properties = properties("http://TEST.invalid");
    final SensorReadingRepository readings = mock(SensorReadingRepository.class);
    final HardAlertRuleEngine hard = mock(HardAlertRuleEngine.class);
    final IotLabStreamMapping mapping = mapping(104);
    final IotLabAlertService service = new IotLabAlertService(properties, readings, hard,
            Clock.fixed(NOW, ZoneOffset.UTC));

    IotLabAlertServiceTest() {
        properties.setEvaluateAlerts(true);
    }

    SensorReading saved(Instant time) {
        var sensor = new Sensor();
        sensor.setZone(mapping.getZone());
        sensor.setType(mapping.getSensorType());
        var reading = new SensorReading();
        reading.setSensor(sensor);
        reading.setRecordAt(time);
        reading.setValue(35.0);
        when(readings.findBySourceAndExternalId("IOTLAB", "TEST-id")).thenReturn(Optional.of(reading));
        return reading;
    }

    @Test
    void flagFalseMeansNoEvaluationOrLookup() {
        properties.setEvaluateAlerts(false);
        service.evaluate(mapping, "TEST-id");
        verifyNoInteractions(hard, readings);
    }

    @Test
    void disabledMappingMeansNoEvaluation() {
        mapping.setEnabled(false);
        service.evaluate(mapping, "TEST-id");
        verifyNoInteractions(hard, readings);
    }

    @Test
    void oldNewestReadingIsSkipped() {
        saved(NOW.minusSeconds(3601));
        service.evaluate(mapping, "TEST-id");
        verifyNoInteractions(hard);
    }

    @Test
    void freshnessBoundaryIsInclusiveAndUsesRecordedTime() {
        var reading = saved(NOW.minusSeconds(3600));
        service.evaluate(mapping, "TEST-id");
        verify(hard).check(reading.getSensor(), reading);
    }

    @Test
    void noSavedReadingAndFutureReadingAreSkipped() {
        service.evaluate(mapping, null);
        saved(NOW.plusMillis(1));
        service.evaluate(mapping, "TEST-id");
        verifyNoInteractions(hard);
    }

    @Test
    void remappedDuplicateDoesNotEvaluateThePreviousZone() {
        var reading = saved(NOW);
        reading.getSensor().setZone(Zone.builder().id(999L).build());
        service.evaluate(mapping, "TEST-id");
        verifyNoInteractions(hard);
    }
}
