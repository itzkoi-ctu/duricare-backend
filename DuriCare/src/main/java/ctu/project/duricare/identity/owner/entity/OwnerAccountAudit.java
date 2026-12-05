package ctu.project.duricare.identity.owner.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "owner_account_audit")
@Getter
@Setter
public class OwnerAccountAudit {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "owner_user_id", nullable = false)
    private Long ownerUserId;
    @Column(name = "actor_user_id", nullable = false)
    private Long actorUserId;
    @Column(nullable = false, length = 16)
    private String action;
    @Column(nullable = false, length = 4000)
    private String reason;
    @Column(name = "from_enabled")
    private Boolean fromEnabled;
    @Column(name = "to_enabled", nullable = false)
    private boolean toEnabled;
    @Column(name = "from_version")
    private Long fromVersion;
    @Column(nullable = false)
    private long version;
    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;
}
