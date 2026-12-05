package ctu.project.duricare.telemetry.iotlab.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import ctu.project.duricare.telemetry.iotlab.entity.IotLabRunLog;

public interface IotLabRunLogRepository extends JpaRepository<IotLabRunLog, Long> {
    List<IotLabRunLog> findTop20ByOrderByStartedAtDescIdDesc();

    Optional<IotLabRunLog> findFirstByOrderByStartedAtDescIdDesc();

    @Modifying
    @Query("delete from IotLabRunLog r where r.startedAt < :cutoff")
    int pruneBefore(@Param("cutoff") Instant cutoff);
}
