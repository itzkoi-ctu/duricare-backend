package ctu.project.DuriCare.knowledge.governance;

import ctu.project.DuriCare.agent.knowledge.KnowledgeEntry.Topic;
import ctu.project.DuriCare.device.enums.GrowthStage;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.util.UUID;

@Entity
@Table(name = "knowledge_chunk_revision", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"revision_id", "chunk_id"}),
        @UniqueConstraint(columnNames = {"revision_id", "position"})})
@Getter
@Setter
public class KnowledgeChunkRevision {
    @Id
    private UUID id = UUID.randomUUID();
    @Column(nullable = false, updatable = false)
    private UUID revisionId;
    @Column(nullable = false, updatable = false)
    private UUID chunkId;
    @Column(nullable = false)
    private int position;
    @Column(nullable = false, length = 200)
    private String title;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private Topic topic;
    @Enumerated(EnumType.STRING)
    @Column(length = 32)
    private GrowthStage stage;
    @Column(nullable = false, columnDefinition = "text")
    private String content;
    @Column(nullable = false, columnDefinition = "text")
    private String originalExcerpt;
    @Column(nullable = false, length = 500)
    private String locator;
    @Column(columnDefinition = "text")
    private String applicabilityNotes;
    @Column(columnDefinition = "text")
    private String measurementNotes;
}
