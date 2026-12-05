package ctu.project.duricare.knowledge.governance.entity;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface KnowledgeSourceRepository extends JpaRepository<KnowledgeSource, UUID> {
    @EntityGraph(attributePaths = "latestRevision")
    @Query("select s from KnowledgeSource s where (:owner is null or s.ownerUserId=:owner) and (:status is null or s.latestRevision.status=:status)")
    Page<KnowledgeSource> visible(Long owner, RevisionStatus status, Pageable page);

    @EntityGraph(attributePaths = "latestRevision")
    @Query("select s from KnowledgeSource s where s.id=:id and (:owner is null or s.ownerUserId=:owner)")
    Optional<KnowledgeSource> visibleOne(UUID id, Long owner);
}
