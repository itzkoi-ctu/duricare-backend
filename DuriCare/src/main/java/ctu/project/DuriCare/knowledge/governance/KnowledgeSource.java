package ctu.project.DuriCare.knowledge.governance;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "knowledge_source")
@Getter
@Setter
public class KnowledgeSource {
    @Id
    private UUID id = UUID.randomUUID();
    @Column(nullable = false, updatable = false)
    private Long ownerUserId;
    @Column(nullable = false, updatable = false)
    private Instant createdAt;
    @Column(nullable = false)
    private Instant updatedAt;
    @Version
    @Column(nullable = false)
    private Long version;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "latest_revision_id")
    private KnowledgeSourceRevision latestRevision;
}
