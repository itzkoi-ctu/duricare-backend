package ctu.project.duricare.identity.expert.entity;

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
import org.hibernate.annotations.Immutable;

/**
 * No credentials, no mutation methods. SQL upgrade also rejects UPDATE/DELETE.
 */
@Entity
@Table(name = "expert_status_audit")
@Immutable
@Getter
public class ExpertStatusAudit {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, updatable = false)
    private Long actorUserId;
    @Column(nullable = false, updatable = false)
    private Long targetUserId;
    @Column(nullable = false, updatable = false)
    private Long profileId;
    @Column(nullable = false, updatable = false, length = 16)
    private String action;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 16)
    private VerificationStatus previousStatus;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 16)
    private VerificationStatus newStatus;
    @Column(nullable = false, updatable = false)
    private Instant occurredAt;
    @Column(nullable = false, updatable = false, columnDefinition = "text")
    private String reason;

    protected ExpertStatusAudit() {
    }

    public ExpertStatusAudit(Long actor, ExpertProfile profile, String action, VerificationStatus previous,
            String reason) {
        this.actorUserId = actor;
        this.targetUserId = profile.getUser().getId();
        this.profileId = profile.getId();
        this.action = action;
        this.previousStatus = previous;
        this.newStatus = profile.getVerificationStatus();
        this.occurredAt = Instant.now();
        this.reason = reason;
    }
}
