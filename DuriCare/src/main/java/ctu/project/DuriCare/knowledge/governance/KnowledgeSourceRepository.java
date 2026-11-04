package ctu.project.DuriCare.knowledge.governance;

import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.*;

import java.util.Optional;
import java.util.UUID;

public interface KnowledgeSourceRepository extends JpaRepository<KnowledgeSource, UUID> {
    @EntityGraph(attributePaths = "latestRevision")
    @Query("select s from KnowledgeSource s where (:owner is null or s.ownerUserId=:owner) and (:status is null or s.latestRevision.status=:status)")
    Page<KnowledgeSource> visible(Long owner, RevisionStatus status, Pageable page);

    @EntityGraph(attributePaths = "latestRevision")
    @Query("select s from KnowledgeSource s where s.id=:id and (:owner is null or s.ownerUserId=:owner)")
    Optional<KnowledgeSource> visibleOne(UUID id, Long owner);
}
