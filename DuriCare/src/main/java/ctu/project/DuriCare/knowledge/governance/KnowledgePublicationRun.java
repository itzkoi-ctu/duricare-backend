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
@Table(name = "knowledge_publication_run")
@Getter
@Setter
public class KnowledgePublicationRun {
    @Id
    private UUID id;
    private UUID jobId;
    private UUID publicationId;
    private long fence;
    @Column(length = 32)
    private String status;
    private Instant startedAt;
    private Instant finishedAt;
    private Instant lastLeaseUntil;
    private int expectedPoints;
    private int verifiedPoints;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String verificationReceipt;
    @Column(length = 64)
    private String receiptHash;
    @Column(length = 32)
    private String errorCode;
}
