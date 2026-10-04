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
    List<Tree> findByZone_Farm_IdOrderByIdAsc(Long farmId);

    @org.springframework.data.jpa.repository.Query("select t.zone.code from Tree t where t.id = :id")
    java.util.Optional<String> findZoneCodeById(@org.springframework.data.repository.query.Param("id") Long id);

    @EntityGraph(attributePaths = "zone")
    List<Tree> findAllByOrderByIdAsc();
}
