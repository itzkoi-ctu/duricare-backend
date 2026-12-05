package ctu.project.duricare.assistant.tool;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import ctu.project.duricare.farm.entity.Tree;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.farm.repository.TreeRepository;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.AuthTestSupport;
import ctu.project.duricare.telemetry.policy.ThresholdPolicy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
