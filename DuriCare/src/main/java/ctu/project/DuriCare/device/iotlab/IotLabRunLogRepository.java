package ctu.project.DuriCare.device.iotlab;

import java.time.Instant;
import java.util.*;

import org.springframework.data.jpa.repository.*;

public interface IotLabRunLogRepository extends JpaRepository<IotLabRunLog, Long> {
    List<IotLabRunLog> findTop20ByOrderByStartedAtDescIdDesc();

    Optional<IotLabRunLog> findFirstByOrderByStartedAtDescIdDesc();

    @Modifying
    @org.springframework.data.jpa.repository.Query("delete from IotLabRunLog r where r.startedAt < :cutoff")
    int pruneBefore(@org.springframework.data.repository.query.Param("cutoff") Instant cutoff);
}
