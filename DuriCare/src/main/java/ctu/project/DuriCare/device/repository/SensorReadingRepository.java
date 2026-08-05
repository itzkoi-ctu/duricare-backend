package ctu.project.DuriCare.device.repository;

import ctu.project.DuriCare.device.entity.SensorReading;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository

public interface SensorReadingRepository extends JpaRepository<SensorReading, Long> {
}
