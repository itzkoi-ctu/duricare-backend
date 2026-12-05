package ctu.project.duricare.alerting.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import ctu.project.duricare.farm.entity.Zone;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "alert")
public class Alert {
    /**
     * Preserve existing source/test construction while acquisition evidence remains optional.
     */
    public Alert(Long id, Zone zone, String type, String severity, AlertSource source, String message,
            Instant createdAt, boolean resolved) {
        this(id, zone, type, severity, source, message, createdAt, resolved, null, null);
    }

    public Alert(Long id, Zone zone, String type, String severity, AlertSource source, String message,
            Instant createdAt, boolean resolved, String acquisitionEvidence) {
        this(id, zone, type, severity, source, message, createdAt, resolved, acquisitionEvidence, null);
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne
    @JoinColumn(name = "zone_id", nullable = false)
    private Zone zone;

    private String type;
    private String severity;

    @Enumerated(EnumType.STRING)
    private AlertSource source;
    @Column(length = 1000)
    private String message;
    private Instant createdAt;
    private boolean resolved;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String acquisitionEvidence;
    @JsonIgnore
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String knowledgeEvidence;
}
