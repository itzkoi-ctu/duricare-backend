package ctu.project.DuriCare.device.repository;

import ctu.project.DuriCare.device.entity.Tree;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository

public interface TreeRepository extends JpaRepository<Tree, Long> {
    List<Tree> findByZoneId(Long zoneId);
}
