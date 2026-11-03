package ctu.project.DuriCare.device.iotlab;

import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface IotLabHealthNotificationRepository extends JpaRepository<IotLabHealthNotificationState, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from IotLabHealthNotificationState s where s.mappingId = :id")
    Optional<IotLabHealthNotificationState> findForUpdate(@Param("id") Long id);
}
