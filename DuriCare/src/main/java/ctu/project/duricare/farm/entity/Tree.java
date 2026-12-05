package ctu.project.duricare.farm.entity;

import java.time.LocalDate;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import lombok.Data;

import ctu.project.duricare.farm.enums.GrowthStage;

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
