package ctu.project.DuriCare.device.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Repository;

import ctu.project.DuriCare.device.entity.Zone;

@Repository
public interface ZoneRepository extends JpaRepository<Zone, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select z from Zone z where z.id = :id")
    Optional<Zone> findByIdForUpdate(@Param("id") Long id);

    Optional<Zone> findByCode(String code);

    @Query("select z.farm.id from Zone z where z.code = :code")
    Optional<Long> findFarmIdByCode(@Param("code") String code);

    @Query("select z.code from Zone z where z.id = :id")
    Optional<String> findCodeById(@Param("id") Long id);

    @EntityGraph(attributePaths = "farm")
    List<Zone> findByFarm_IdOrderByCodeAsc(Long farmId);

    @EntityGraph(attributePaths = "farm")
    List<Zone> findAllByOrderByCodeAsc();
}
