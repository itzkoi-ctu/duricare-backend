package ctu.project.DuriCare.device.entity;


import jakarta.persistence.*;
import lombok.Data;

import java.time.Instant;

@Entity
@Table(name = "sensor_reading", uniqueConstraints = @UniqueConstraint(
        name = "uk_sensor_reading_source_external", columnNames = {"source", "external_id"}))
@Data
public class SensorReading {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "sensor_id", nullable = false)
    private Sensor sensor;

    @Column(nullable = false)
    private Double value;

    @Column(nullable = false)
    private Instant recordAt;

    // Provenance only: NULL for legacy/MQTT, IOTLAB for the mapped platform feed.
    private String source;

    @Column(name = "external_id")
    private String externalId;
    @Column(nullable = false, columnDefinition = "smallint default 0")
    private short identityVersion;
    private Long sourceStreamId;
    private Long sourceAssignmentId;
    private Instant receivedAt;
    private Instant acceptedAt;
    private java.util.UUID receiptId;
    @Column(length = 24)
    private String timeBasis;
    @Column(length = 24)
    private String identityAssurance;
    @Column(length = 128)
    private String signatureKeyId;
    @Column(length = 64)
    private String observedUnit;
    @Column(length = 512)
    private String identityEvidenceRef;

}
