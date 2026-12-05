package ctu.project.duricare.telemetry.mqtt.service;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.mqtt.exception.MqttSoilFailure;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;
import ctu.project.duricare.telemetry.source.exception.SourceIdentityException;
import ctu.project.duricare.telemetry.source.repository.SourceAssignmentRepository;
import ctu.project.duricare.telemetry.source.service.IdempotentReadingWriter;

@Service
@RequiredArgsConstructor
public class MqttSoilAcquisition implements IMqttSoilAcquisition {
    private static final Logger LOG = LoggerFactory.getLogger(MqttSoilAcquisition.class);
    private final MqttSoilPolicy policy;
    private final SourceAssignmentRepository assignments;
    private final IdempotentReadingWriter writer;
    private final SensorReadingRepository readings;

    @Override
    public Optional<SensorReading> ingest(String topic, Sensor sensor, double value, Instant received) {
        policy.requireReady();
        var found = assignments.findLegacyMqttRoute(topic, sensor.getId());
        if (found.size() != 1) {
            LOG.warn("MQTT soil rejected reason={}", found.isEmpty() ? "MS_ROUTE_MISSING"
                    : "SOURCE_MQTT_CHANNEL_AMBIGUOUS");
            return Optional.empty();
        }
        var route = found.get(0);
        try {
            var saved = writer.write(new IdempotentReadingWriter.Acquisition(route.getSourceStreamId(), route.getId(),
                    sensor.getId(), null, null, value, received, received, received, UUID.randomUUID(),
                    "SERVER_RECEIVED_TIME", "ROUTING_ONLY", sensor.getUnit(), null, null));
            var reading = readings.findById(saved.readingId());
            reading.ifPresent(r -> r.setDataBasis(policy.basis(route.getSourceStreamId())));
            return reading;
        } catch (MqttSoilFailure expected) {
            if (expected.status() != 409) {
                throw expected;
            }
            LOG.warn("MQTT soil rejected reason={}", expected.getMessage());
            return Optional.empty();
        } catch (SourceIdentityException expected) {
            if (!"SOURCE_STALE_ASSIGNMENT".equals(expected.getReason())
                    && !"SOURCE_STREAM_UNAVAILABLE".equals(expected.getReason())) {
                throw expected;
            }
            LOG.warn("MQTT soil rejected reason=SOURCE_STALE_ASSIGNMENT");
            return Optional.empty();
        }
    }
}
