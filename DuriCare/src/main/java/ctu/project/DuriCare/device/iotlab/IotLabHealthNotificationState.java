package ctu.project.DuriCare.device.iotlab;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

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
