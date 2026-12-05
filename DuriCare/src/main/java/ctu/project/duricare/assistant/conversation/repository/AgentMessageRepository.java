package ctu.project.duricare.assistant.conversation.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import ctu.project.duricare.assistant.conversation.entity.AgentMessage;

public interface AgentMessageRepository extends JpaRepository<AgentMessage, Long> {
    List<AgentMessage> findByConversation_IdOrderByIdDesc(UUID conversationId, Pageable pageable);

    List<AgentMessage> findByConversation_IdOrderByIdAsc(UUID conversationId);

    List<AgentMessage> findByConversation_IdOrderByIdAsc(UUID conversationId, Pageable pageable);

    void deleteByConversation_Id(UUID conversationId);
}
