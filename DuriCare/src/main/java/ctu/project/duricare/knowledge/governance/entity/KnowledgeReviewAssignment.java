package ctu.project.duricare.knowledge.governance.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "knowledge_review_assignment")
@Getter
@Setter
public class KnowledgeReviewAssignment {
    @Id
    private UUID id = UUID.randomUUID();
    @Column(nullable = false, updatable = false)
    private UUID revisionId;
    @Column(nullable = false, updatable = false)
    private Long reviewerUserId;
    @Column(nullable = false, updatable = false)
    private Long assignedBy;
    @Column(nullable = false, updatable = false)
    private Instant assignedAt;
    @Column(nullable = false, updatable = false, columnDefinition = "text")
    private String assignmentReason;
    @Version
    @Column(nullable = false)
    private Long version;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private AssignmentStatus status = AssignmentStatus.ACTIVE;
    private Instant closedAt;
    private Long closedBy;
    @Column(columnDefinition = "text")
    private String closureReason;
    @Column(updatable = false)
    private UUID replacesAssignmentId;
}
