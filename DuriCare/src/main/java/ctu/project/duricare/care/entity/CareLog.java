package ctu.project.duricare.care.entity;

import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import lombok.Data;

import ctu.project.duricare.farm.entity.Tree;
import ctu.project.duricare.farm.entity.Zone;

@Entity
@Data
@Table(name = "care_log")
public class CareLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "zone_id")
    private Zone zone;

    @ManyToOne
    @JoinColumn(name = "tree_id")
    private Tree tree;

    private String actionType;

    private String note;

    private String performBy;
    private Instant performedAt;
}
