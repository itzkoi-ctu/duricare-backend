package ctu.project.duricare.telemetry.mqtt.service;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import ctu.project.duricare.telemetry.mqtt.repository.MqttSoilRepository;
import org.springframework.stereotype.Service;

import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.exception.SourceIdentityException;
import ctu.project.duricare.telemetry.source.repository.SourceAssignmentRepository;
import ctu.project.duricare.telemetry.source.service.IdempotentReadingWriter;

/**
 * Legacy topic/channel provenance only. No publisher or device authentication is claimed.
 */
@Service
public class MqttIdentityAdapter {
    private final SourceIdentityProperties properties;
    private final SourceAssignmentRepository assignments;
    private final IdempotentReadingWriter writer;
    private final SensorReadingRepository readings;
    private final MqttSoilRepository soil;

    public MqttIdentityAdapter(SourceIdentityProperties properties, SourceAssignmentRepository assignments, IdempotentReadingWriter writer, SensorReadingRepository readings) {
        this(properties, assignments, writer, readings, null);
    }

    @Autowired
    public MqttIdentityAdapter(SourceIdentityProperties properties, SourceAssignmentRepository assignments, IdempotentReadingWriter writer, SensorReadingRepository readings, MqttSoilRepository soil) {
        this.properties = properties;
        this.assignments = assignments;
        this.writer = writer;
        this.readings = readings;
        this.soil = soil;
    }


    public Optional<SensorReading> ingest(String topic, Sensor sensor, double value, Instant received) {
        if (!properties.metadataEnabled() || topic == null) {
            return Optional.empty();
        }
        var matches = assignments.findLegacyMqttRoute(topic, sensor.getId());
        if (matches.isEmpty()) {
            return Optional.empty();
        }
        if (matches.size() != 1) {
            throw SourceIdentityException.conflict("SOURCE_MQTT_CHANNEL_AMBIGUOUS");
        }
        var a = matches.get(0);
        var saved = writer.write(new IdempotentReadingWriter.Acquisition(a.getSourceStreamId(), a.getId(),
                sensor.getId(), null, null, value, received, received, received, UUID.randomUUID(),
                "SERVER_RECEIVED_TIME", "ROUTING_ONLY", sensor.getUnit(), null, null));
        var reading = readings.findById(saved.readingId()).orElseThrow();
        if (soil != null) { soil.annotate(java.util.List.of(reading)); }
        return Optional.of(reading);
    }
}
