package ctu.project.duricare.farm.layout.service;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import ctu.project.duricare.farm.dto.ZoneRequest;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.layout.config.FarmVisualSettings;
import ctu.project.duricare.farm.repository.FarmRepository;
import ctu.project.duricare.farm.repository.TreeRepository;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.farm.service.ZoneService;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.telemetry.repository.SensorRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class FarmVisualZoneCompatibilityTest {
    final ZoneRepository zones = mock(ZoneRepository.class);
    final FarmRepository farms = mock(FarmRepository.class);
    final TreeRepository trees = mock(TreeRepository.class);
    final SensorRepository sensors = mock(SensorRepository.class);
    final CurrentUserContext users = mock(CurrentUserContext.class);
    Zone setup() {
        var zone = Zone.builder().id(41L).code("ZONE-A").farm(Farm.builder().id(1L).name("TEST").build()).build();
        when(zones.findById(41L)).thenReturn(Optional.of(zone));
        return zone;
    }
    ZoneService service(boolean flag) {
        return new ZoneService(zones, farms, trees, sensors, users, new FarmVisualSettings(flag));
    }
    @Test
    void enabledRenameRefusedBeforeMutation() {
        var z = setup();
        assertThatThrownBy(() -> service(true).update(41L, new ZoneRequest(1L, "NEW", "Name", 1.0, "TEST", null, null)))
                .hasMessage("FV_ZONE_CODE_CHANGE_REQUIRES_COORDINATION");
        assertThat(z.getCode()).isEqualTo("ZONE-A");
        verifyNoInteractions(farms, trees, sensors);
    }
    @Test
    void enabledTransferRefusedBeforeMutation() {
        var z = setup();
        assertThatThrownBy(
                () -> service(true).update(41L, new ZoneRequest(2L, "ZONE-A", "Name", 1.0, "TEST", null, null)))
                .hasMessage("FV_ZONE_TRANSFER_REQUIRES_COORDINATION");
        assertThat(z.getFarm().getId()).isEqualTo(1);
        verifyNoInteractions(farms, trees, sensors);
    }
    @Test
    void enabledSameCodeMetadataPreservesIdentity() {
        var z = setup();
        when(farms.findById(1L)).thenReturn(Optional.of(z.getFarm()));
        when(trees.findByZoneId(41L)).thenReturn(List.of());
        when(zones.save(z)).thenReturn(z);
        var out = service(true).update(41L, new ZoneRequest(1L, "ZONE-A", "New name", 2.3, "TEST", null, null));
        assertThat(out.id()).isEqualTo(41);
        assertThat(out.name()).isEqualTo("New name");
        verifyNoInteractions(sensors);
    }
    @Test
    void disabledFeatureLegacyRenameUnchanged() {
        var z = setup();
        when(farms.findById(1L)).thenReturn(Optional.of(z.getFarm()));
        when(trees.findByZoneId(41L)).thenReturn(List.of());
        when(zones.save(z)).thenReturn(z);
        var out = service(false).update(41L, new ZoneRequest(1L, "NEW", "Name", 1.0, "TEST", null, null));
        assertThat(out.code()).isEqualTo("NEW");
    }
}
