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
@Table(name = "source_stream")
@Getter
@Setter
public class SourceStream {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "provider_id", nullable = false)
    private Long providerId;
    @Column(name = "node_id", nullable = true)
    private Long nodeId;
    @Column(name = "external_namespace", nullable = false, length = 1024)
    private String externalNamespace;
    @Column(name = "external_id", nullable = false, length = 255)
    private String externalId;
    @Enumerated(EnumType.STRING)
    @Column(name = "sensor_type", nullable = false, length = 32)
    private SensorType sensorType;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "retired_at", nullable = true)
    private Instant retiredAt;
}
