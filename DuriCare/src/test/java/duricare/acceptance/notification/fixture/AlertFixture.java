package duricare.acceptance.notification.fixture;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Outside the application scan root. Uses existing disposable table, never generates DDL. */
@Entity
@Table(name = "alert")
@Getter
@Setter
@NoArgsConstructor
public class AlertFixture {
    @Id
    private Long id;
    @Column(name = "zone_id")
    private Long zoneId;
    private String source;
    private String message;
    @Column(name = "created_at")
    private Instant createdAt;
    private boolean resolved;

    public AlertFixture(Long id, Long zoneId, Instant createdAt) {
        this.id = id;
        this.zoneId = zoneId;
        this.createdAt = createdAt;
        this.source = "HARD";
        this.message = "TEST JPA public alert";
    }
}
