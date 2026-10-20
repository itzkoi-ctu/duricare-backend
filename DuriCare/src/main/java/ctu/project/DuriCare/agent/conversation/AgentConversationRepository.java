package ctu.project.DuriCare.agent.conversation;

import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.*;

public interface AgentConversationRepository extends JpaRepository<AgentConversation, UUID> {
    List<AgentConversation> findByUser_IdOrderByUpdatedAtDescIdDesc(Long userId);

    List<AgentConversation> findByUser_IdOrderByUpdatedAtDescIdDesc(Long userId, org.springframework.data.domain.Pageable pageable);

    Optional<AgentConversation> findByIdAndUser_Id(UUID id, Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from AgentConversation c where c.id = :id and c.user.id = :userId")
    Optional<AgentConversation> findOwnedForUpdate(@Param("id") UUID id, @Param("userId") Long userId);
}
