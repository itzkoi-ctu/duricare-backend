package ctu.project.duricare.alerting;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import ctu.project.duricare.alerting.entity.Alert;
import ctu.project.duricare.alerting.entity.AlertSource;
import ctu.project.duricare.alerting.repository.AlertRepository;
import ctu.project.duricare.alerting.service.AlertCleanupService;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.repository.ZoneRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AlertCleanupServiceTest {
    @Test
    void keepsNewestPerZoneAndTypeExpiresOnlyOldAgenticAndIsIdempotent() {
        var alerts = mock(AlertRepository.class);
        var zones = mock(ZoneRepository.class);
        var zone1 = Zone.builder().id(1L).code("ZONE-01").build();
        var zone2 = Zone.builder().id(2L).code("ZONE-02").build();
        Instant now = Instant.now();
        Alert old = new Alert(1L, zone1, "TEMPERATURE", "INFO", AlertSource.HARD, "old", now.minusSeconds(60), false);
        Alert newest = new Alert(2L, zone1, "TEMPERATURE", "INFO", AlertSource.HARD, "new", now, false);
        Alert tie = new Alert(3L, zone1, "TEMPERATURE", "INFO", AlertSource.HARD, "tie", now, false);
        Alert otherType = new Alert(4L, zone1, "AIR_HUMIDITY", "INFO", AlertSource.HARD, "other", now, false);
        Alert stale = new Alert(5L, zone1, "AGENTIC_ASSESSMENT", "WARNING", AlertSource.AGENTIC, "stale",
                now.minus(Duration.ofDays(21)), false);
        Alert fresh = new Alert(6L, zone1, "AGENTIC_ASSESSMENT", "WARNING", AlertSource.AGENTIC, "fresh", now, false);
        Alert otherZone = new Alert(7L, zone2, "TEMPERATURE", "INFO", AlertSource.HARD, "other zone", now, false);
        var all = List.of(old, newest, tie, otherType, stale, fresh, otherZone);
        when(zones.findAllByOrderByCodeAsc()).thenReturn(List.of(zone1, zone2));
        when(zones.findByIdForUpdate(1L)).thenReturn(Optional.of(zone1));
        when(zones.findByIdForUpdate(2L)).thenReturn(Optional.of(zone2));
        for (var zone : List.of(zone1, zone2)) {
            when(alerts.findByZoneIdAndResolvedFalse(zone.getId()))
                    .thenAnswer(call -> all.stream().filter(a -> a.getZone() == zone && !a.isResolved()).toList());
        }
        var service = new AlertCleanupService(alerts, zones);
        var result = service.cleanup();
        assertThat(result.unresolvedBefore()).isEqualTo(7);
        assertThat(result.hardDuplicatesResolved()).isEqualTo(2);
        assertThat(result.staleAgenticResolved()).isEqualTo(1);
        assertThat(result.unresolvedAfter()).isEqualTo(4);
        assertThat(all.stream().filter(a -> !a.isResolved()).toList()).containsExactly(tie, otherType, fresh,
                otherZone);
        var again = service.cleanup();
        assertThat(again.hardDuplicatesResolved()).isZero();
        assertThat(again.staleAgenticResolved()).isZero();
        assertThat(again.unresolvedAfter()).isEqualTo(4);
    }
}
