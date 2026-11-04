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
@Table(name = "knowledge_publication_event")
@Getter
@Setter
public class KnowledgePublicationEvent {
    @Id
    private UUID id;
    private UUID sourceId;
    private UUID publicationId;
    private UUID jobId;
    private UUID runId;
    @Column(length = 32)
    private String actorKind;
    private Long actorUserId;
    private Instant occurredAt;
    @Column(length = 32)
    private String action;
    @Column(length = 32)
    private String previousStatus;
    @Column(length = 32)
    private String newStatus;
    @Column(columnDefinition = "text")
    private String reason;
    private UUID requestId;
    @Column(length = 64)
    private String requestFingerprint;
    @Column(length = 32)
    private String operation;
    private Integer responseStatus;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String responseSnapshot;
}
