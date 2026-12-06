package ctu.project.duricare.notification.dto;

import ctu.project.duricare.notification.dto.NotificationModels.Delivery;
import ctu.project.duricare.notification.dto.NotificationModels.SendTarget;

public record DeliveryAttempt(Delivery delivery, SendTarget target) {
    @Override
    public String toString() {
        return "DeliveryAttempt[recipient=REDACTED]";
    }
}
