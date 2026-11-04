package ctu.project.DuriCare.device.entity;


import ctu.project.DuriCare.device.enums.AlertSource;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;


@Data
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "alert")
public class Alert {
    /**
     * Preserve existing source/test construction while acquisition evidence remains optional.
     */
    public Alert(Long id, Zone zone, String type, String severity, AlertSource source,
                 String message, Instant createdAt, boolean resolved) {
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


    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String acquisitionEvidence;
    @com.fasterxml.jackson.annotation.JsonIgnore
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String knowledgeEvidence;
}
