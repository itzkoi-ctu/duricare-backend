package ctu.project.DuriCare.agent.conversation;

import ctu.project.DuriCare.auth.User;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "agent_conversation", indexes = @Index(name = "idx_conversation_user_updated", columnList = "user_id,updated_at"))
@Getter
@Setter
public class AgentConversation {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;
    @Column(length = 128)
    private String zoneCode;
    @Column(nullable = false, length = 60)
    private String title;
    @Column(nullable = false, updatable = false)
    private Instant createdAt;
    @Column(nullable = false)
    private Instant updatedAt;
}
