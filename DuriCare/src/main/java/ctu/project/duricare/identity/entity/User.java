package ctu.project.duricare.identity.entity;

import java.time.Instant;
import java.util.Locale;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Check;

import ctu.project.duricare.farm.entity.Farm;

@Entity
@Table(name = "app_user", uniqueConstraints = @UniqueConstraint(name = "uk_app_user_email", columnNames = "email"))
@Check(name = "ck_app_user_role_farm", constraints = "(role in ('ADMIN', 'EXPERT') and farm_id is null) or (role = 'OWNER' and farm_id is not null)")
@Getter
@Setter
@NoArgsConstructor
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 254)
    private String email;
    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Role role;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "farm_id", foreignKey = @ForeignKey(name = "fk_app_user_farm"))
    private Farm farm;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();
    @Column(nullable = false, columnDefinition = "boolean default true")
    private boolean enabled = true;

    // OWNER session epoch and administrative compare-and-set version. Explicit expansion only.
    @Column(name = "owner_auth_version", nullable = false, columnDefinition = "bigint default 0")
    private long ownerAuthVersion;

    public Long getFarmId() {
        return farm == null ? null : farm.getId();
    }

    @PrePersist
    @PreUpdate
    void validateScope() {
        if (email == null || email.isBlank()) {
            throw new IllegalStateException("User email is required");
        }
        email = email.strip().toLowerCase(Locale.ROOT);
        if (role == null || (role != Role.OWNER && farm != null)
                || (role == Role.OWNER && (getFarmId() == null || getFarmId() <= 0))) {
            throw new IllegalStateException("ADMIN/EXPERT must be global; OWNER must have a farm");
        }
    }
}
