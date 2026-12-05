package ctu.project.duricare.telemetry.iotlab.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import ctu.project.duricare.alerting.service.HardAlertRuleEngine;
import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabStreamMapping;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;

/**
 * Called only after the full pending window and progress have been committed.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class IotLabAlertService implements IIotLabAlertService {
    private final IotLabProperties properties;
    private final SensorReadingRepository readings;
    private final HardAlertRuleEngine hardAlerts;
    private final Clock iotLabClock;

    @Override
    public void evaluate(IotLabStreamMapping mapping, String newestSavedExternalId) {
        if (!mapping.isEnabled() || !properties.isEvaluateAlerts()) {
            decision(mapping, "skipped disabled");
            return;
        }
        var saved = newestSavedExternalId != null
                ? readings.findBySourceAndExternalId("IOTLAB", newestSavedExternalId).orElse(null)
                : mapping.getLastResultTime() == null
                        ? null
                        : readings.findIoTCheckpointReading(mapping.getZone().getCode(), mapping.getSensorType(),
                                mapping.getLastResultTime()).orElse(null);
        if (saved == null || !mapping.getZone().getId().equals(saved.getSensor().getZone().getId())
                || mapping.getSensorType() != saved.getSensor().getType()) {
            decision(mapping, "skipped no saved reading");
            return;
        }
        Instant now = iotLabClock.instant();
        if (saved.getRecordAt().isBefore(now.minus(Duration.ofMinutes(properties.getAlertMaxAgeMinutes())))) {
            decision(mapping, "skipped old");
            return;
        }
        if (saved.getRecordAt().isAfter(now)) {
            decision(mapping, "skipped future");
            return;
        }
        hardAlerts.check(saved.getSensor(), saved);
        decision(mapping, "evaluated");
    }

    private void decision(IotLabStreamMapping mapping, String decision) {
        log.info("IoT Lab alert decision mappingId={} streamId={} zoneId={} decision={}", mapping.getId(),
                mapping.getStreamId(), mapping.getZone().getId(), decision);
    }
}
