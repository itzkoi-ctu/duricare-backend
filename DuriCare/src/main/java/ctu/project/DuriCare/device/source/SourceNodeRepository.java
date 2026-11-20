package ctu.project.DuriCare.device.source;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SourceNodeRepository extends JpaRepository<SourceNode, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_READ)
    @org.springframework.data.jpa.repository.Query("select n from SourceNode n where n.id=:id")
    java.util.Optional<SourceNode> lockForAssignment(@org.springframework.data.repository.query.Param("id") Long id);
}
