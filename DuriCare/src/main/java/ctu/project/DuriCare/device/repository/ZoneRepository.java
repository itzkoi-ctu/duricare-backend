package ctu.project.DuriCare.device.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ctu.project.DuriCare.device.entity.Zone;

@Repository
public interface ZoneRepository extends JpaRepository<Zone, Long> {
    Optional<Zone> findByCode(String code);

    @EntityGraph(attributePaths = "farm")
    List<Zone> findAllByOrderByCodeAsc();
}
