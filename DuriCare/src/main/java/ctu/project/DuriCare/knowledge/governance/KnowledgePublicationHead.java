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
