package ctu.project.duricare.telemetry.iotlab.repository;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import ctu.project.duricare.telemetry.iotlab.entity.IotLabStreamMapping;

public interface IotLabStreamMappingRepository extends JpaRepository<IotLabStreamMapping, Long> {
    @EntityGraph(attributePaths = "zone")
    List<IotLabStreamMapping> findAllByOrderByStreamIdAsc();

    @EntityGraph(attributePaths = "zone")
    List<IotLabStreamMapping> findByEnabledTrueOrderByStreamIdAsc();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<IotLabStreamMapping> findBySourceStreamId(Long sourceStreamId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from IotLabStreamMapping m where m.id=:id")
    Optional<IotLabStreamMapping> lock(Long id);

    boolean existsByStreamIdAndIdNot(Long streamId, Long id);
}
