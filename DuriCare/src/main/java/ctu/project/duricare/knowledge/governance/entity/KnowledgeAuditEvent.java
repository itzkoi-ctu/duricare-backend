package ctu.project.duricare.knowledge.governance.entity;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "knowledge_audit_event")
@Getter
@Setter
public class KnowledgeAuditEvent {
    @Id
    private UUID id = UUID.randomUUID();
    @Column(nullable = false, updatable = false)
    private UUID sourceId;
    @Column(updatable = false)
    private UUID revisionId;
    @Column(updatable = false)
    private UUID assignmentId;
    @Column(nullable = false, updatable = false)
    private Long actorUserId;
    @Column(nullable = false, updatable = false)
    private Instant occurredAt;
    @Column(nullable = false, updatable = false, length = 32)
    private String action;
    @Enumerated(EnumType.STRING)
    @Column(updatable = false, length = 32)
    private RevisionStatus previousStatus;
    @Enumerated(EnumType.STRING)
    @Column(updatable = false, length = 32)
    private RevisionStatus newStatus;
    @Column(updatable = false, columnDefinition = "text")
    private String reason;
    @Column(updatable = false)
    private Long previousVersion;
    @Column(updatable = false)
    private Long newVersion;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, updatable = false, columnDefinition = "jsonb")
    private Map<String, Object> metadata;
}
