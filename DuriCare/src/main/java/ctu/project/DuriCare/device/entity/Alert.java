package ctu.project.DuriCare.device.entity;


import ctu.project.DuriCare.device.enums.AlertSource;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;


@Data
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "alert")
public class Alert {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne
    @JoinColumn(name = "zone_id", nullable = false)
    private Zone zone;

    private String type;
    private String severity;


    @Enumerated(EnumType.STRING)
    private AlertSource source;
    @Column(length = 1000)
    private String message;
    private Instant createdAt;
    private boolean resolved;



}
