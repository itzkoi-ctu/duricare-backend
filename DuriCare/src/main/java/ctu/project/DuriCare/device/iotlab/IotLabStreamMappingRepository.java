package ctu.project.DuriCare.device.iotlab;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;

public interface IotLabStreamMappingRepository extends JpaRepository<IotLabStreamMapping, Long> {
    @EntityGraph(attributePaths = "zone")
    List<IotLabStreamMapping> findAllByOrderByStreamIdAsc();

    @EntityGraph(attributePaths = "zone")
    List<IotLabStreamMapping> findByEnabledTrueOrderByStreamIdAsc();

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    java.util.Optional<IotLabStreamMapping> findBySourceStreamId(Long sourceStreamId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select m from IotLabStreamMapping m where m.id=:id")
    java.util.Optional<IotLabStreamMapping> lock(Long id);

    boolean existsByStreamIdAndIdNot(Long streamId, Long id);
}
