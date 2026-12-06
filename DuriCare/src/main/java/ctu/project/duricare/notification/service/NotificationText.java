package ctu.project.duricare.notification.service;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import ctu.project.duricare.notification.dto.NotificationModels.SendTarget;

public final class NotificationText {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm")
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    private NotificationText() {
    }

    public static String render(SendTarget target) {
        String kind = target.kind().equals("HARD") ? "Cảnh báo ngưỡng" : "Nhận định AI";
        return "DuriCare · Vườn #" + target.farmId() + " / " + target.zoneCode() + "\n" + kind + " · "
                + TIME.format(target.createdAt()) + " (UTC+7)\n" + target.text();
    }
}
