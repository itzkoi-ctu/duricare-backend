package ctu.project.DuriCare.device.iotlab;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;

public interface IotLabStreamMappingRepository extends JpaRepository<IotLabStreamMapping, Long> {
    @EntityGraph(attributePaths = "zone")
    List<IotLabStreamMapping> findAllByOrderByStreamIdAsc();

    @EntityGraph(attributePaths = "zone")
    List<IotLabStreamMapping> findByEnabledTrueOrderByStreamIdAsc();

    boolean existsByStreamIdAndIdNot(Long streamId, Long id);
}
