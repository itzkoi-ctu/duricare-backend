package ctu.project.duricare.notification.service;

import ctu.project.duricare.notification.dto.ZoneNotification;

public interface NotificationSender {
    void send(String message);

    default boolean scoped() {
        return false;
    }

    default boolean route(ZoneNotification event) {
        return false;
    }
}
