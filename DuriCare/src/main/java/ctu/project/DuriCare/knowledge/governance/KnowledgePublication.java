package ctu.project.DuriCare.knowledge.governance;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Explicit SQL owns constraints/transitions. Never serialize this mapping as a DTO.
 */
@Entity
@Table(name = "knowledge_publication")
@Getter
@Setter
public class KnowledgePublication {
    @Id
    private UUID id;
    private UUID sourceId;
    private UUID revisionId;
    private int revisionNumber;
    private long generation;
    private long approvedRevisionVersion;
    private UUID decisionId;
    @Column(columnDefinition = "text")
    private String tierPolicyVersion;
    @Column(columnDefinition = "text")
    private String assessedTier;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String approvalBinding;
    @Column(length = 64)
    private String approvalHash;
    private Long requestedBy;
    private Instant requestedAt;
    @Column(columnDefinition = "text")
    private String requestReason;
    private boolean disclosureConfirmed;
    private int projectionVersion;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String manifest;
    @Column(length = 64)
    private String manifestHash;
    private int chunkCount;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String fingerprint;
    @Column(length = 64)
    private String fingerprintHash;
    @Column(length = 32)
    private String status;
    private UUID acceptedRunId;
    private Instant activatedAt;
    private Instant supersededAt;
    private Instant revokedAt;
}
