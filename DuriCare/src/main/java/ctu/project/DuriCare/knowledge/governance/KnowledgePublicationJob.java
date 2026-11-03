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
