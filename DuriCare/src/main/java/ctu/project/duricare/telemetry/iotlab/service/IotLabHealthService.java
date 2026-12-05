package ctu.project.duricare.telemetry.iotlab.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.notification.service.NotificationSender;
import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabHealthNotificationState;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabMappingProgress;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabStreamMapping;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabHealthNotificationRepository;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabMappingProgressRepository;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabStreamMappingRepository;

@Service
@RequiredArgsConstructor
@Slf4j
public class IotLabHealthService implements IIotLabHealthService {
    private final IotLabProperties properties;
    private final IotLabStreamMappingRepository mappings;
    private final IotLabMappingProgressRepository progress;
    private final IotLabHealthNotificationRepository notifications;
    private final NotificationSender sender;
    private final PlatformTransactionManager transactions;
    private final Clock iotLabClock;

    @Override
    @Scheduled(scheduler = "iotLabHealthScheduler", fixedDelayString = "${iotlab.health-check-interval-ms:60000}", initialDelayString = "${iotlab.health-check-interval-ms:60000}")
    public void check() {
        if (!properties.isHealthNotify()) {
            return;
        }
        try {
            var configured = mappings.findByEnabledTrueOrderByStreamIdAsc();
            Map<Long, IotLabMappingProgress> states = new HashMap<>();
            progress.findAllById(configured.stream().map(IotLabStreamMapping::getId).toList())
                    .forEach(s -> states.put(s.getMappingId(), s));
            for (var mapping : configured) {
                try {
                    Instant now = iotLabClock.instant();
                    var p = states.get(mapping.getId());
                    boolean blocked = p != null && p.getBlockedSince() != null;
                    boolean stale = mapping.getLastResultTime() == null || mapping.getLastResultTime()
                            .isBefore(now.minus(Duration.ofMinutes(properties.getFreshnessWarnMinutes())));
                    String state = blocked ? "BLOCKED" : stale ? "STALE" : "READY";
                    boolean unhealthy = blocked || stale;
                    Boolean send = new TransactionTemplate(transactions).execute(tx -> {
                        var record = notifications.findForUpdate(mapping.getId()).orElseGet(() -> {
                            var fresh = new IotLabHealthNotificationState();
                            fresh.setMappingId(mapping.getId());
                            return fresh;
                        });
                        if (record.isNotified() == unhealthy) {
                            return false;
                        }
                        // Reserve the transition before external delivery: no repeat after restart.
                        record.setNotified(unhealthy);
                        record.setNotifiedState(state);
                        record.setTransitionedAt(now);
                        notifications.saveAndFlush(record);
                        return true;
                    });
                    if (Boolean.TRUE.equals(send)) {
                        sender.send("[DuriCare IoT Lab pipeline] " + (unhealthy ? "UNHEALTHY" : "RECOVERED") + "\nzone="
                                + safeZone(mapping.getZone().getCode()) + " (id=" + mapping.getZone().getId() + ")"
                                + "\nstreamId=" + mapping.getStreamId() + "\nlastResultTime="
                                + mapping.getLastResultTime() + "\nstate=" + state);
                        log.info("IoT Lab health transition mappingId={} streamId={} state={}", mapping.getId(),
                                mapping.getStreamId(), state);
                    }
                } catch (RuntimeException failure) {
                    log.warn("IoT Lab health check failed mappingId={}", mapping.getId());
                }
            }
        } catch (RuntimeException failure) {
            log.warn("IoT Lab health check could not load mapping state");
        }
    }

    private static String safeZone(String code) {
        if (code == null) {
            return "unknown";
        }
        String safe = code.replaceAll("[\\p{Cntrl}]", " ");
        return safe.substring(0, Math.min(120, safe.length()));
    }
}
