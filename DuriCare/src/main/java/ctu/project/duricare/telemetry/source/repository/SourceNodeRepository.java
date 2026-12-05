package ctu.project.duricare.telemetry.source.repository;

import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import ctu.project.duricare.telemetry.source.entity.SourceNode;

public interface SourceNodeRepository extends JpaRepository<SourceNode, Long> {
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select n from SourceNode n where n.id=:id")
    Optional<SourceNode> lockForAssignment(@Param("id") Long id);
}
