package ctu.project.duricare.assistant.tool;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import ctu.project.duricare.alerting.entity.Alert;
import ctu.project.duricare.alerting.entity.AlertSource;
import ctu.project.duricare.alerting.repository.AlertRepository;
import ctu.project.duricare.assistant.dto.AlertEntry;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.AuthTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AlertToolTest {
    private final ZoneRepository zoneRepository = mock(ZoneRepository.class);
    private final AlertRepository alertRepository = mock(AlertRepository.class);
    private final AlertTool tool = new AlertTool(zoneRepository, alertRepository, AuthTestSupport.adminContext());

    @Test
    void mapsBothSourcesFromUnresolvedQueryForResolvedZoneId() {
        prepareZone();
        Instant timestamp = Instant.parse("2026-09-09T03:00:00Z");
        Alert hard = new Alert();
        hard.setType("TEMPERATURE");
        hard.setSeverity("INFO");
        hard.setSource(AlertSource.HARD);
        hard.setMessage("Temperature 40 outside range");
        hard.setCreatedAt(timestamp);
        Alert agentic = new Alert();
        agentic.setSource(AlertSource.AGENTIC);
        when(alertRepository.findByZoneIdAndResolvedFalse(42L)).thenReturn(List.of(hard, agentic));

        assertThat(tool.getAlerts("ZONE-02")).containsExactly(
                new AlertEntry("TEMPERATURE", "INFO", "HARD", "Temperature 40 outside range", timestamp),
                new AlertEntry(null, null, "AGENTIC", null, null));
    }

    @Test
    void missingZoneAndBlankCodeDoNotQueryAlerts() {
        when(zoneRepository.findByCode("MISSING")).thenReturn(Optional.empty());
        assertThat(tool.getAlerts("MISSING")).isEmpty();
        assertThat(tool.getAlerts(null)).isEmpty();
        assertThat(tool.getAlerts(" ")).isEmpty();
        verifyNoInteractions(alertRepository);
    }

    @Test
    void missingDataAndLookupFailuresReturnEmpty() {
        prepareZone();
        when(alertRepository.findByZoneIdAndResolvedFalse(42L)).thenReturn(List.of()).thenReturn(null)
                .thenThrow(new IllegalStateException("Database unavailable"));
        assertThat(tool.getAlerts("ZONE-02")).isEmpty();
        assertThat(tool.getAlerts("ZONE-02")).isEmpty();
        assertThat(tool.getAlerts("ZONE-02")).isEmpty();
        when(zoneRepository.findByCode("ZONE-02")).thenThrow(new IllegalStateException("Lookup failed"));
        assertThat(tool.getAlerts("ZONE-02")).isEmpty();
    }

    @Test
    void missingSourceDoesNotDiscardAlert() {
        prepareZone();
        when(alertRepository.findByZoneIdAndResolvedFalse(42L)).thenReturn(Arrays.asList(null, new Alert()));
        assertThat(tool.getAlerts("ZONE-02")).containsExactly(new AlertEntry(null, null, null, null, null));
    }

    private void prepareZone() {
        Zone zone = new Zone();
        zone.setId(42L);
        when(zoneRepository.findByCode("ZONE-02")).thenReturn(Optional.of(zone));
    }
}
