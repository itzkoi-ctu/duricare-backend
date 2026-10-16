package ctu.project.DuriCare.device.alert;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;

import ctu.project.DuriCare.device.entity.Alert;
import ctu.project.DuriCare.device.enums.AlertSource;
import ctu.project.DuriCare.device.repository.AlertRepository;
import ctu.project.DuriCare.device.repository.ZoneRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AlertCleanupService {
    private final AlertRepository alerts;
    private final ZoneRepository zones;

    public record CleanupResult(int unresolvedBefore, int hardDuplicatesResolved,
                                int staleAgenticResolved, int hardAlertsKept, int unresolvedAfter, Instant cutoff) {
    }

    /**
     * Dev/admin utility, invoked explicitly only; never run automatically on startup.
     */
    @Transactional
    public CleanupResult cleanup() {
        Instant cutoff = Instant.now().minus(Duration.ofHours(12));
        int before = 0;
        int hardResolved = 0;
        int staleResolved = 0;
        int kept = 0;
        // Same parent-row lock as the HARD rule engine, so cleanup and ingestion cannot race.
        for (var zone : zones.findAllByOrderByCodeAsc()) {
            zones.findByIdForUpdate(zone.getId()).orElseThrow();
            var open = new ArrayList<>(alerts.findByZoneIdAndResolvedFalse(zone.getId()));
            before += open.size();
            open.sort(Comparator.comparing(Alert::getCreatedAt,
                            Comparator.nullsLast(Comparator.reverseOrder()))
                    .thenComparing(Alert::getId, Comparator.nullsLast(Comparator.reverseOrder())));
            Set<String> hardTypes = new HashSet<>();
            var changed = new ArrayList<Alert>();
            for (Alert alert : open) {
                if (alert.getSource() == AlertSource.HARD) {
                    if (hardTypes.add(alert.getType())) {
                        kept++;
                        continue;
                    }
                    hardResolved++;
                } else if (alert.getSource() == AlertSource.AGENTIC && alert.getCreatedAt() != null
                        && alert.getCreatedAt().isBefore(cutoff)) {
                    staleResolved++;
                } else {
                    continue;
                }
                alert.setResolved(true);
                changed.add(alert);
            }
            if (!changed.isEmpty()) alerts.saveAll(changed);
        }
        return new CleanupResult(before, hardResolved, staleResolved, kept,
                before - hardResolved - staleResolved, cutoff);
    }
}
