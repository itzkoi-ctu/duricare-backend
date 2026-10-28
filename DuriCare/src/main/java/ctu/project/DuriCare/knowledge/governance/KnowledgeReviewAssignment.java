package ctu.project.DuriCare.knowledge.governance;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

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
