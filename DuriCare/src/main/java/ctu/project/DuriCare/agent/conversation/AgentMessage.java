package ctu.project.DuriCare.agent.conversation;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "agent_message", indexes = @Index(name = "idx_message_conversation_id", columnList = "conversation_id,id"))
@Getter
@Setter
public class AgentMessage {
    public enum Role {USER, ASSISTANT}

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id", nullable = false)
    private AgentConversation conversation;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Role role;
    @Column(nullable = false, columnDefinition = "text")
    private String content;
    private String modelUsed;
    @Column(nullable = false, columnDefinition = "text")
    private String toolsUsed = "[]";
    private Long latencyMs;
    @Column(nullable = false, updatable = false)
    private Instant createdAt;
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String acquisitionEvidence;
    @com.fasterxml.jackson.annotation.JsonIgnore
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String knowledgeEvidence;
}
