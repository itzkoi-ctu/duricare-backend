package ctu.project.duricare.knowledge.publication.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Explicit SQL owns constraints/transitions. Never serialize this mapping as a DTO.
 */
@Entity
@Table(name = "knowledge_publication_job")
@Getter
@Setter
public class KnowledgePublicationJob {
    @Id
    private UUID id;
    private UUID publicationId;
    @Column(length = 32)
    private String kind;
    private UUID previousJobId;
    @Column(length = 32)
    private String status;
    @Column(length = 32)
    private String phase;
    private Instant createdAt;
    private Instant updatedAt;
    private long claimCount;
    private int maxClaims;
    private Instant nextAttemptAt;
    @Column(length = 32)
    private String errorCode;
    private long fence;
    private UUID leaseOwner;
    private Instant leaseUntil;
    private UUID currentRunId;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String cleanupTarget;
}
