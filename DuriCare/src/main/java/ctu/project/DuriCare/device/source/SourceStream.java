package ctu.project.DuriCare.device.source;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

import ctu.project.DuriCare.device.enums.SensorType;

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
