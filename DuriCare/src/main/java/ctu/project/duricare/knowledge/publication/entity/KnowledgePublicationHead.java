package ctu.project.duricare.knowledge.publication.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Explicit SQL owns constraints/transitions. Never serialize this mapping as a DTO.
 */
@Entity
@Table(name = "knowledge_publication_head")
@Getter
@Setter
public class KnowledgePublicationHead {
    @Id
    private UUID sourceId;
    private long version;
    private long generation;
    private UUID activePublicationId;
    private UUID pendingPublicationId;
    private Instant updatedAt;
}
