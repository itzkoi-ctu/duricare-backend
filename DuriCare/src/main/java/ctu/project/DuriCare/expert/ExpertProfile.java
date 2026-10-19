package ctu.project.DuriCare.expert;

import ctu.project.DuriCare.auth.*;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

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
        if (user == null || user.getRole() != Role.EXPERT || user.getFarmId() != null)
            throw new IllegalStateException("Only EXPERT accounts may have a profile");
        updatedAt = Instant.now();
    }
}
