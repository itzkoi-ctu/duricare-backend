package ctu.project.duricare.assistant.tool;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import ctu.project.duricare.assistant.dto.CareHistoryEntry;
import ctu.project.duricare.care.entity.CareLog;
import ctu.project.duricare.care.repository.CareLogRepository;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.AuthTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CareHistoryToolTest {
    private final ZoneRepository zoneRepository = mock(ZoneRepository.class);
    private final CareLogRepository careLogRepository = mock(CareLogRepository.class);
    private final CareHistoryTool tool = new CareHistoryTool(zoneRepository, careLogRepository,
            AuthTestSupport.adminContext());

    @Test
    void preservesNewestFirstOrderAndMapsPerformerWithRequestedLimit() {
        prepareZone();
        var latest = entry(0);
        when(careLogRepository.findByZoneIdOrderByPerformedAtDesc(42L)).thenReturn(List.of(latest, entry(1)));

        assertThat(tool.getCareHistory("ZONE-02", 1))
                .containsExactly(new CareHistoryEntry("WATERING", "Watered zone", "Tester", latest.getPerformedAt()));
    }

    @Test
    void omittedAndNonPositiveLimitsDefaultToFive() {
        prepareZone();
        when(careLogRepository.findByZoneIdOrderByPerformedAtDesc(42L))
                .thenReturn(IntStream.range(0, 7).mapToObj(this::entry).toList());

        assertThat(tool.getCareHistory("ZONE-02", null)).hasSize(5);
        assertThat(tool.getCareHistory("ZONE-02", 0)).hasSize(5);
        assertThat(tool.getCareHistory("ZONE-02", -1)).hasSize(5);
    }

    @Test
    void missingZoneAndBlankCodeReturnEmptyWithoutCareQuery() {
        when(zoneRepository.findByCode("MISSING")).thenReturn(Optional.empty());

        assertThat(tool.getCareHistory("MISSING", null)).isEmpty();
        assertThat(tool.getCareHistory(null, null)).isEmpty();
        assertThat(tool.getCareHistory(" ", null)).isEmpty();
        verifyNoInteractions(careLogRepository);
    }

    @Test
    void missingHistoryAndRepositoryFailureReturnEmpty() {
        prepareZone();
        when(careLogRepository.findByZoneIdOrderByPerformedAtDesc(42L)).thenReturn(List.of())
                .thenThrow(new IllegalStateException("Database unavailable"));

        assertThat(tool.getCareHistory("ZONE-02", null)).isEmpty();
        assertThat(tool.getCareHistory("ZONE-02", null)).isEmpty();
    }

    private void prepareZone() {
        Zone zone = new Zone();
        zone.setId(42L);
        when(zoneRepository.findByCode("ZONE-02")).thenReturn(Optional.of(zone));
    }

    private CareLog entry(int hoursAgo) {
        CareLog log = new CareLog();
        log.setActionType("WATERING");
        log.setNote("Watered zone");
        log.setPerformBy("Tester");
        log.setPerformedAt(Instant.parse("2026-09-08T03:00:00Z").minusSeconds(hoursAgo * 3600L));
        return log;
    }
}
