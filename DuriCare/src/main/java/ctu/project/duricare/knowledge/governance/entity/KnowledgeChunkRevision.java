package ctu.project.duricare.knowledge.governance.entity;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import lombok.Getter;
import lombok.Setter;

import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry.Topic;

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
