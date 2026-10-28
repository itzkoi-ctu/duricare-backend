package ctu.project.DuriCare.knowledge.governance;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import ctu.project.DuriCare.agent.knowledge.KnowledgeEntry.Tier;

import java.time.Instant;
import java.util.*;

@Entity
@Table(name = "knowledge_review_decision")
@Getter
@Setter
public class KnowledgeReviewDecision {
    @Id
    private UUID id = UUID.randomUUID();
    @Column(nullable = false, updatable = false)
    private UUID assignmentId;
    @Column(nullable = false, updatable = false)
    private UUID revisionId;
    @Column(nullable = false, updatable = false)
    private Long reviewerUserId;
    @Column(nullable = false, updatable = false)
    private Instant decidedAt;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 32)
    private RevisionStatus outcome;
    @Column(nullable = false, updatable = false, columnDefinition = "text")
    private String reason;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 32)
    private Tier assessedTier;
    @Column(updatable = false, columnDefinition = "text")
    private String tierRationale;
    @Column(nullable = false, updatable = false)
    private boolean conflictOfInterestDeclared;
    @Column(nullable = false, updatable = false)
    private boolean checkedSource;
    @Column(nullable = false, updatable = false)
    private boolean checkedFaithfulness;
    @Column(nullable = false, updatable = false)
    private boolean checkedApplicability;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, updatable = false, columnDefinition = "jsonb")
    private List<GovernanceDtos.ChunkComment> chunkComments = List.of();
}
