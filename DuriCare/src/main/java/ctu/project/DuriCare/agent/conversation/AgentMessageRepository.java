package ctu.project.DuriCare.agent.conversation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Pageable;

import java.util.*;

public interface AgentMessageRepository extends JpaRepository<AgentMessage, Long> {
    List<AgentMessage> findByConversation_IdOrderByIdDesc(UUID conversationId, Pageable pageable);

    List<AgentMessage> findByConversation_IdOrderByIdAsc(UUID conversationId);

    List<AgentMessage> findByConversation_IdOrderByIdAsc(UUID conversationId, Pageable pageable);

    void deleteByConversation_Id(UUID conversationId);
}
