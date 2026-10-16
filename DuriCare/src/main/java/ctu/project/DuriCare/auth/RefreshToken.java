package ctu.project.DuriCare.auth;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "refresh_token", indexes = {
        @Index(name = "idx_refresh_token_user", columnList = "user_id"),
        @Index(name = "idx_refresh_token_family", columnList = "family_id"),
        @Index(name = "idx_refresh_token_cleanup", columnList = "revoked,expires_at")})
@Getter
@Setter
@NoArgsConstructor
public class RefreshToken {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, foreignKey = @ForeignKey(name = "fk_refresh_token_user"))
    private User user;
    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    private String tokenHash;
    // Hibernate schema update backfills each existing B2 session with its own random UUID.
    @Column(name = "family_id", nullable = false, updatable = false)
    @org.hibernate.annotations.ColumnDefault("gen_random_uuid()")
    private UUID familyId = UUID.randomUUID();
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;
    @Column(nullable = false)
    private boolean revoked = false;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public Long getUserId() {
        return user == null ? null : user.getId();
    }

    @PrePersist
    @PreUpdate
    void validateHash() {
        if (familyId == null) throw new IllegalStateException("Refresh token family is required");
        if (tokenHash == null || !tokenHash.matches("[0-9a-f]{64}")) {
            throw new IllegalStateException("Refresh token must be stored as a SHA-256 hex hash");
        }
    }
}
