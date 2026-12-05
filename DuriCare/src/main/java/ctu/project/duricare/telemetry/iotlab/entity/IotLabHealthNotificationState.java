package ctu.project.duricare.telemetry.iotlab.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "iotlab_health_notification_state")
@Getter
@Setter
public class IotLabHealthNotificationState {
    @Id
    private Long mappingId;
    @Column(nullable = false)
    private boolean notified;
    private Instant transitionedAt;
    @Column(length = 16)
    private String notifiedState;
    @Version
    private Long version;
}
