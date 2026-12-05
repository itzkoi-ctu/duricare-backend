package ctu.project.duricare.telemetry.iotlab.service;

import java.time.Instant;

import org.springframework.beans.factory.annotation.Autowired;
import ctu.project.duricare.telemetry.mqtt.repository.MqttSoilRepository;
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
public class IotLabReadingWriter {
    private final SensorReadingRepository readings;
    private final MqttSoilRepository soil;

    public IotLabReadingWriter(SensorReadingRepository readings) {
        this(readings, null);
    }

    @Autowired
    public IotLabReadingWriter(SensorReadingRepository readings, MqttSoilRepository soil) {
        this.readings = readings;
        this.soil = soil;
    }


    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void insert(Sensor sensor, String externalId, double value, Instant resultTime) {
        if (soil != null && sensor.getType() != null && sensor.getType().isSoilChemistry()) {
            soil.legacyUnitBarrier(sensor.getId());
        }
        SensorReading reading = new SensorReading();
        reading.setSensor(sensor);
        reading.setSource("IOTLAB");
        reading.setExternalId(externalId);
        reading.setValue(value);
        reading.setRecordAt(resultTime);
        readings.saveAndFlush(reading);
    }
}
