package ctu.project.duricare.telemetry.iotlab.service;

import java.time.Instant;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;

/**
 * Dedicated proxy/transaction per insert. A duplicate rollback never poisons the next row.
 */
@Service
@RequiredArgsConstructor
public class IotLabReadingWriter {
    private final SensorReadingRepository readings;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void insert(Sensor sensor, String externalId, double value, Instant resultTime) {
        SensorReading reading = new SensorReading();
        reading.setSensor(sensor);
        reading.setSource("IOTLAB");
        reading.setExternalId(externalId);
        reading.setValue(value);
        reading.setRecordAt(resultTime);
        readings.saveAndFlush(reading);
    }
}
