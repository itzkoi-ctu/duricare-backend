package ctu.project.duricare.assistant.conversation.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import ctu.project.duricare.assistant.conversation.entity.AgentConversation;

public interface AgentConversationRepository extends JpaRepository<AgentConversation, UUID> {
    List<AgentConversation> findByUser_IdOrderByUpdatedAtDescIdDesc(Long userId);

    List<AgentConversation> findByUser_IdOrderByUpdatedAtDescIdDesc(Long userId, Pageable pageable);

    Optional<AgentConversation> findByIdAndUser_Id(UUID id, Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from AgentConversation c where c.id = :id and c.user.id = :userId")
    Optional<AgentConversation> findOwnedForUpdate(@Param("id") UUID id, @Param("userId") Long userId);
}
