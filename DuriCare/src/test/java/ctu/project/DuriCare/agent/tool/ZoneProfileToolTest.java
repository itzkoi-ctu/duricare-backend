package ctu.project.DuriCare.agent.tool;

import java.time.LocalDate;
import java.util.*;

import ctu.project.DuriCare.auth.AuthTestSupport;
import ctu.project.DuriCare.device.alert.ThresholdPolicy;
import ctu.project.DuriCare.device.entity.*;
import ctu.project.DuriCare.device.enums.GrowthStage;
import ctu.project.DuriCare.device.repository.*;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ZoneProfileToolTest {
    @Test
    void usesTheLowestIdRepresentativeTreeAndSameThresholdPolicyAsOverview() {
        var zones = mock(ZoneRepository.class);
        var trees = mock(TreeRepository.class);
        var users = AuthTestSupport.adminContext();
        var policy = spy(new ThresholdPolicy());
        when(zones.findByCode("zoneA")).thenReturn(Optional.of(Zone.builder().id(1L).code("zoneA").build()));
        Tree first = new Tree();
        first.setId(1L);
        first.setGrowthStage(GrowthStage.RA_HOA);
        first.setVariety("Monthong");
        first.setPlantingDate(LocalDate.of(2022, 1, 1));
        Tree second = new Tree();
        second.setId(2L);
        second.setGrowthStage(GrowthStage.DAU_TRAI);
        when(trees.findByZoneId(1L)).thenReturn(List.of(second, first));
        var profile = new ZoneProfileTool(zones, trees, policy, users).getZoneProfile("zoneA");
        assertThat(profile.growthStage()).isEqualTo(GrowthStage.RA_HOA);
        assertThat(profile.variety()).isEqualTo("Monthong");
        assertThat(profile.plantingDate()).isEqualTo(first.getPlantingDate());
        assertThat(profile.metrics().get("SOIL_MOISTURE")).isEqualTo(new ZoneProfileTool.TargetRange(70., 80.));
        verify(policy).getTemperatureRange();
        verify(policy).getAirHumidityRange();
        verify(policy).getSoilMoistureRange(GrowthStage.RA_HOA);
    }
}
