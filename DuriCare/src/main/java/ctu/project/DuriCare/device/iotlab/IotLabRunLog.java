package ctu.project.DuriCare.device.iotlab;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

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
