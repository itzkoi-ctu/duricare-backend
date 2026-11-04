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
@Table(name = "source_provider")
@Getter
@Setter
public class SourceProvider {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "code", nullable = false, length = 64)
    private String code;
    @Column(name = "adapter_kind", nullable = false, length = 24)
    private String adapterKind;
    @Column(name = "config_ref", nullable = false, length = 128)
    private String configRef;
    @Column(name = "display_name", nullable = true, length = 200)
    private String displayName;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "retired_at", nullable = true)
    private Instant retiredAt;
}
