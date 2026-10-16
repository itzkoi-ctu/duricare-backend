package ctu.project.DuriCare.device.iotlab;

import java.time.Instant;

import ctu.project.DuriCare.device.entity.*;
import ctu.project.DuriCare.device.repository.SensorReadingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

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
