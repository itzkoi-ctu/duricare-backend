package ctu.project.duricare.telemetry.source.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lombok.Getter;
import lombok.Setter;

import ctu.project.duricare.telemetry.dto.SensorType;

/**
 * Identity is append-only once referenced; explicit SQL installs database guards.
 */
@Entity
@Table(name = "source_assignment")
@Getter
@Setter
public class SourceAssignment {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "source_stream_id", nullable = false)
    private Long sourceStreamId;
    @Column(name = "version", nullable = false)
    private Long version;
    @Column(name = "sensor_id", nullable = false)
    private Long sensorId;
    @Column(name = "zone_id", nullable = false)
    private Long zoneId;
    @Column(name = "farm_id", nullable = false)
    private Long farmId;
    @Enumerated(EnumType.STRING)
    @Column(name = "sensor_type", nullable = false, length = 32)
    private SensorType sensorType;
    @Column(name = "effective_from", nullable = false)
    private Instant effectiveFrom;
    @Column(name = "effective_to", nullable = true)
    private Instant effectiveTo;
    @Column(name = "expected_unit", nullable = true, length = 64)
    private String expectedUnit;
    @Column(name = "expected_external_sensor_id", nullable = true, length = 255)
    private String expectedExternalSensorId;
    @Column(name = "mqtt_topic", nullable = true, length = 1024)
    private String mqttTopic;
    @Column(name = "created_by", nullable = false)
    private Long createdBy;
    @Column(name = "reason", nullable = false, length = 1000)
    private String reason;
    @Column(name = "supersedes_id", nullable = true)
    private Long supersedesId;
}
