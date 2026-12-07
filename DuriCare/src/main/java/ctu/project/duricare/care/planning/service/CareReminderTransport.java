package ctu.project.duricare.care.planning.service;

import java.util.Optional;

import ctu.project.duricare.care.planning.dto.CareReminderTarget;

public interface CareReminderTransport {
    Optional<CareReminderTarget> current(long actor, long farm, long zone);

    String send(CareReminderTarget target, String message);
}
