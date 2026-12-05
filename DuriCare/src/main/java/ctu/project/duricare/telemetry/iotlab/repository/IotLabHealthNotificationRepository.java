package ctu.project.duricare.telemetry.iotlab.repository;

import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import ctu.project.duricare.telemetry.iotlab.entity.IotLabHealthNotificationState;

public interface IotLabHealthNotificationRepository extends JpaRepository<IotLabHealthNotificationState, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from IotLabHealthNotificationState s where s.mappingId = :id")
    Optional<IotLabHealthNotificationState> findForUpdate(@Param("id") Long id);
}
