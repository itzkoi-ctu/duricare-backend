package ctu.project.duricare.identity.expert.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import lombok.Getter;
import lombok.Setter;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;

@Entity
@Table(name = "expert_profile")
@Getter
@Setter
public class ExpertProfile {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true, updatable = false)
    private User user;
    @Column(nullable = false, length = 200)
    private String fullName;
    @Column(length = 300)
    private String affiliation;
    @Column(nullable = false, columnDefinition = "text")
    private String specialties;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private VerificationStatus verificationStatus = VerificationStatus.PENDING;
    @Column(columnDefinition = "text")
    private String verificationNote;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "verified_by")
    private User verifiedBy;
    private Instant verifiedAt;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "suspended_by")
    private User suspendedBy;
    private Instant suspendedAt;
    @Column(columnDefinition = "text")
    private String suspensionReason;
    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();
    @Column(nullable = false)
    private Instant updatedAt = Instant.now();
    @Version
    private long version;

    @PrePersist
    @PreUpdate
    void validate() {
        if (user == null || user.getRole() != Role.EXPERT || user.getFarmId() != null) {
            throw new IllegalStateException("Only EXPERT accounts may have a profile");
        }
        updatedAt = Instant.now();
    }
}
