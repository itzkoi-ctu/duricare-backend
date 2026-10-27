package ctu.project.DuriCare.device.iotlab;

import ctu.project.DuriCare.device.entity.Zone;
import ctu.project.DuriCare.device.enums.SensorType;
import jakarta.persistence.*;

import java.time.Instant;

import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "iotlab_stream_mapping")
@Getter
@Setter
public class IotLabStreamMapping {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long providerId;
    private Long sourceStreamId;
    @Column(nullable = false, unique = true)
    private Long streamId;
    @Column(nullable = false)
    private Long stationId;
    @ManyToOne
    @JoinColumn(name = "zone_id", nullable = false)
    private Zone zone;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SensorType sensorType;
    @Column(nullable = true)
    private Long expectedSensorId;
    private String expectedUnit;
    // Diagnostic only; does not confirm calibration or perform unit conversion.
    @Column(length = 64)
    private String lastObservedUnit;
    @Column(nullable = false)
    private boolean enabled;
    private Instant lastResultTime;
    private Instant lastSuccessAt;
    private String lastError;
    // Durable oldest-first backfill state; inclusive boundary deliberately replays ties.
    private Instant pendingFrom;
    private Instant pendingTo;
    private Instant pendingEnd;
    @Version
    private Long version;
}
