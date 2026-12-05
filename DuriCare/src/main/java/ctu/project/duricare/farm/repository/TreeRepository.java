package ctu.project.duricare.farm.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import ctu.project.duricare.farm.entity.Tree;
import ctu.project.duricare.farm.service.TreeZoneLookup;

@Repository
public interface TreeRepository extends TreeZoneLookup, JpaRepository<Tree, Long> {
    List<Tree> findByZoneId(Long zoneId);

    @EntityGraph(attributePaths = "zone")
    List<Tree> findByZone_Farm_IdOrderByIdAsc(Long farmId);

    @Query("select t.zone.code from Tree t where t.id = :id")
    Optional<String> findZoneCodeById(@Param("id") Long id);

    @EntityGraph(attributePaths = "zone")
    List<Tree> findAllByOrderByIdAsc();
}
