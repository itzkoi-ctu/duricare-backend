package ctu.project.DuriCare.knowledge.governance;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "knowledge_source_revision", uniqueConstraints = @UniqueConstraint(columnNames = {"source_id", "revision_number"}))
@Getter
@Setter
public class KnowledgeSourceRevision {
    @Id
    private UUID id = UUID.randomUUID();
    @Column(nullable = false, updatable = false)
    private UUID sourceId;
    @Column(nullable = false, updatable = false)
    private int revisionNumber = 1;
    @Column(updatable = false)
    private UUID baseRevisionId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private RevisionStatus status = RevisionStatus.DRAFT;
    @Version
    @Column(nullable = false)
    private Long version;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private GovernanceDtos.Metadata metadata;
    @Column(nullable = false, updatable = false)
    private Instant createdAt;
    @Column(nullable = false)
    private Instant updatedAt;
    private Instant submittedAt;
    private Instant closedAt;
    private Long submittedBy;
    @Column(columnDefinition = "text")
    private String withdrawalReason;
    private String tierPolicyVersion;
    // Explicit save marker: a successful PUT must advance version even with a fixed Clock/identical text.
    @Column(nullable = false)
    private long draftSaveSequence;
}
