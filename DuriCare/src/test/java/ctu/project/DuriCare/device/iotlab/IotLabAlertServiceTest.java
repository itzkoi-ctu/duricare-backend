package ctu.project.DuriCare.device.iotlab;

import java.time.*;
import java.util.*;

import org.junit.jupiter.api.Test;
import ctu.project.DuriCare.device.alert.HardAlertRuleEngine;
import ctu.project.DuriCare.device.entity.*;
import ctu.project.DuriCare.device.repository.SensorReadingRepository;

import static org.mockito.Mockito.*;
import static ctu.project.DuriCare.device.iotlab.IotLabTestSupport.*;

class IotLabAlertServiceTest {
    final IotLabProperties properties = properties("http://TEST.invalid");
    final SensorReadingRepository readings = mock(SensorReadingRepository.class);
    final HardAlertRuleEngine hard = mock(HardAlertRuleEngine.class);
    final IotLabStreamMapping mapping = mapping(104);
    final IotLabAlertService service = new IotLabAlertService(properties, readings, hard, Clock.fixed(NOW, ZoneOffset.UTC));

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
