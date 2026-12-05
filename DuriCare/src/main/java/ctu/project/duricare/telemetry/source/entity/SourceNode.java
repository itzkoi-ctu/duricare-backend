package ctu.project.duricare.telemetry.source.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
@Table(name = "source_node")
@Getter
@Setter
public class SourceNode {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "provider_id", nullable = false)
    private Long providerId;
    @Column(name = "kind", nullable = false, length = 16)
    private String kind;
    @Column(name = "external_id", nullable = false, length = 255)
    private String externalId;
    @Column(name = "display_name", nullable = true, length = 200)
    private String displayName;
    @Column(name = "credential_binding_ref", nullable = true, length = 128)
    private String credentialBindingRef;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "retired_at", nullable = true)
    private Instant retiredAt;
}
