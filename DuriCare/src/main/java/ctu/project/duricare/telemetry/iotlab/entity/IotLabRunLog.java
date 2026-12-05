package ctu.project.duricare.telemetry.iotlab.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import lombok.Getter;
import lombok.Setter;

import ctu.project.duricare.telemetry.iotlab.dto.IotLabRunTrigger;

@Entity
@Table(name = "iotlab_run_log", indexes = @Index(name = "idx_iotlab_run_started", columnList = "startedAt"))
@Getter
@Setter
public class IotLabRunLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Instant startedAt;
    private Instant completedAt;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private IotLabRunTrigger trigger;
    @Column(nullable = false, length = 32)
    private String outcome;
    @Column(nullable = false, columnDefinition = "text")
    private String statsJson;
}
