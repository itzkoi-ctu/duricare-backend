package ctu.project.duricare.farm.entity;

import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import ctu.project.duricare.telemetry.entity.Sensor;

@Entity
@Table(name = "zone")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Zone extends AbstractJpaEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String code;

    private String name;
    private Double area;
    private String soilType;

    @ManyToOne
    @JoinColumn(name = "farm_id")
    private Farm farm;

    @OneToMany(mappedBy = "zone", cascade = CascadeType.ALL)
    private List<Tree> trees;

    @OneToMany(mappedBy = "zone", cascade = CascadeType.ALL)
    private List<Sensor> sensors;
}
