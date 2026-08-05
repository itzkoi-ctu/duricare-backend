package ctu.project.DuriCare.device.entity;


import ctu.project.DuriCare.device.enums.SensorType;
import jakarta.persistence.*;
import lombok.Data;

@Entity
@Table(name = "sensor")
@Data
public class Sensor {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    private SensorType type;

    private String unit;

    @ManyToOne
    @JoinColumn(name = "zone_id")
    private Zone zone;


}
