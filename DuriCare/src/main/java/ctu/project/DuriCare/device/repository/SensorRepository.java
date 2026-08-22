package ctu.project.DuriCare.device.repository;


import ctu.project.DuriCare.device.entity.Sensor;
import ctu.project.DuriCare.device.enums.SensorType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.List;

@Repository

public interface SensorRepository extends JpaRepository<Sensor, Long> {
    // Dung dung cho luong ingest: 1 zone + 1 type -> dung 1 sensor
    Optional<Sensor> findByZoneCodeAndType(String zoneCode, SensorType type);

    List<Sensor> findByZoneCode(String zoneCode);
}
