package ctu.project.DuriCare.device.repository;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ctu.project.DuriCare.device.entity.Tree;

@Repository
public interface TreeRepository extends JpaRepository<Tree, Long> {
    List<Tree> findByZoneId(Long zoneId);

    @EntityGraph(attributePaths = "zone")
    List<Tree> findAllByOrderByIdAsc();
}
