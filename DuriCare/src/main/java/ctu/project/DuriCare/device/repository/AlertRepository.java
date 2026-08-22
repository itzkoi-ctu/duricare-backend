package ctu.project.DuriCare.device.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import ctu.project.DuriCare.device.entity.Alert;

public interface AlertRepository extends JpaRepository<Alert, Long>{
        List<Alert> findByZoneIdAndResolvedFalse(Long zoneId);

}
