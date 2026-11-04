package ctu.project.DuriCare.device.mqtt;

import ctu.project.DuriCare.device.source.*;
import ctu.project.DuriCare.device.entity.*;
import ctu.project.DuriCare.device.repository.SensorReadingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;

/**
 * Legacy topic/channel provenance only. No publisher or device authentication is claimed.
 */
@Service
@RequiredArgsConstructor
public class MqttIdentityAdapter {
    private final SourceIdentityProperties properties;
    private final SourceAssignmentRepository assignments;
    private final IdempotentReadingWriter writer;
    private final SensorReadingRepository readings;

    public Optional<SensorReading> ingest(String topic, Sensor sensor, double value, Instant received) {
        if (!properties.metadataEnabled() || topic == null) return Optional.empty();
        var matches = assignments.findLegacyMqttRoute(topic, sensor.getId());
        if (matches.isEmpty()) return Optional.empty();
        if (matches.size() != 1) throw SourceIdentityException.conflict("SOURCE_MQTT_CHANNEL_AMBIGUOUS");
        var a = matches.get(0);
        var saved = writer.write(new IdempotentReadingWriter.Acquisition(a.getSourceStreamId(), a.getId(), sensor.getId(), null, null, value, received, received, received, UUID.randomUUID(), "SERVER_RECEIVED_TIME", "ROUTING_ONLY", sensor.getUnit(), null, null));
        return Optional.of(readings.findById(saved.readingId()).orElseThrow());
    }
}
