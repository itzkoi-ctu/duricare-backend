package ctu.project.duricare.telemetry.mqtt.service;

import java.time.Instant;
import java.util.Optional;

import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;

/** Chemistry admission never supplies a legacy fallback. */
public interface IMqttSoilAcquisition {
    Optional<SensorReading> ingest(String topic, Sensor sensor, double value, Instant received);
}
