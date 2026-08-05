package ctu.project.DuriCare.device.entity;


import ctu.project.DuriCare.device.enums.GrowthStage;
import jakarta.persistence.*;
import lombok.Data;

import java.time.LocalDate;

@Entity
@Table(name = "tree")
@Data
public class Tree {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String variety;
    private LocalDate plantingDate;

    @Enumerated(EnumType.STRING)
    private GrowthStage growthStage;

    @ManyToOne
    @JoinColumn(name = "zone_id")
    private Zone zone;
}
