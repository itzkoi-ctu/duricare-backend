package ctu.project.DuriCare.auth;

import ctu.project.DuriCare.device.service.*;
import ctu.project.DuriCare.device.repository.*;
import ctu.project.DuriCare.device.entity.*;
import ctu.project.DuriCare.device.dto.CareLogRequest;
import ctu.project.DuriCare.device.alert.ThresholdPolicy;
import ctu.project.DuriCare.device.enums.AlertSource;
import org.junit.jupiter.api.*;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ScopedRepositoryTest {
    final ZoneRepository zones = mock(ZoneRepository.class);
    final CurrentUserContext users = new CurrentUserContext(zones);
    final FarmRepository farms = mock(FarmRepository.class);
    final TreeRepository trees = mock(TreeRepository.class);
    final SensorRepository sensors = mock(SensorRepository.class);
    final SensorReadingRepository readings = mock(SensorReadingRepository.class);
    final AlertRepository alerts = mock(AlertRepository.class);
    final ctu.project.DuriCare.device.iotlab.IotLabMappingProgressRepository mappingProgress = mock(ctu.project.DuriCare.device.iotlab.IotLabMappingProgressRepository.class);
    final WeatherService weather = mock(WeatherService.class);

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void overviewScopesEveryQueryIncludingTrendsAndInsight() {
        when(farms.findById(1L)).thenReturn(Optional.of(Farm.builder().id(1L).name("Own farm").build()));
        try (var scope = users.withIdentity(new CurrentUserContext.Identity("owner@test.invalid", Role.OWNER, 1L, false))) {
            var result = new OverviewService(new OverviewDatabaseReader(zones, farms, trees, sensors, readings, alerts, new ThresholdPolicy(), users, mappingProgress), weather, mock(jakarta.persistence.EntityManagerFactory.class)).getOverview(1L, 24);
            assertThat(result.farmName()).isEqualTo("Own farm");
        }
        verify(mappingProgress).findObservedCadencesForFarm(1L);
        verify(zones).findByFarm_IdOrderByCodeAsc(1L);
        verify(trees).findByZone_Farm_IdOrderByIdAsc(1L);
        verify(sensors).findByZone_Farm_Id(1L);
        verify(readings).findLatestReadingsForFarm(1L);
        verify(readings).findSoilMoistureHourlyAveragesForFarm(eq(1L), any());
        verify(alerts).findByZone_Farm_IdAndResolvedFalseOrderByCreatedAtDesc(1L);
        verify(alerts).findFirstByZone_Farm_IdAndSourceOrderByCreatedAtDesc(1L, AlertSource.AGENTIC);
        verify(zones, never()).findAllByOrderByCodeAsc();
        verify(trees, never()).findAllByOrderByIdAsc();
        verify(sensors, never()).findAll();
        verify(readings, never()).findLatestReadingsPerSensor();
        verify(readings, never()).findSoilMoistureHourlyAveragesSince(any());
        verify(alerts, never()).findByResolvedFalseOrderByCreatedAtDesc();
        verify(alerts, never()).findFirstBySourceOrderByCreatedAtDesc(any());
    }

    @Test
    void directForeignOverviewFailsBeforeAnyRepositoryReads() {
        try (var scope = users.withIdentity(new CurrentUserContext.Identity("owner@test.invalid", Role.OWNER, 1L, false))) {
            assertThatThrownBy(() -> new OverviewService(new OverviewDatabaseReader(zones, farms, trees, sensors, readings, alerts, new ThresholdPolicy(), users, mappingProgress), weather, mock(jakarta.persistence.EntityManagerFactory.class)).getOverview(2L, 24))
                    .isInstanceOf(ForbiddenException.class);
        }
        verifyNoInteractions(zones, farms, trees, sensors, readings, alerts, weather, mappingProgress);
    }

    @Test
    void zoneAndCareListsFilterInRepositoriesAndCareTreeCannotCrossFarm() {
        var care = mock(CareLogRepository.class);
        Zone own = Zone.builder().id(10L).code("OWN").farm(Farm.builder().id(1L).build()).build();
        Zone other = Zone.builder().id(20L).code("OTHER").farm(Farm.builder().id(2L).build()).build();
        when(zones.findCodeById(10L)).thenReturn(Optional.of("OWN"));
        when(zones.findFarmIdByCode("OWN")).thenReturn(Optional.of(1L));
        when(zones.findFarmIdByCode("OTHER")).thenReturn(Optional.of(2L));
        when(zones.findById(10L)).thenReturn(Optional.of(own));
        Tree foreign = new Tree();
        foreign.setZone(other);
        when(trees.findById(20L)).thenReturn(Optional.of(foreign));
        try (var scope = users.withIdentity(new CurrentUserContext.Identity("owner@test.invalid", Role.OWNER, 1L, false))) {
            new ZoneService(zones, farms, trees, sensors, users, new ctu.project.DuriCare.device.farmvisual.FarmVisualSettings(false)).getAll();
            var service = new CareLogService(care, zones, trees, users);
            service.getAll(null);
            assertThatThrownBy(() -> service.create(new CareLogRequest(10L, 20L, "WATER", "test", "test", null)))
                    .isInstanceOf(ForbiddenException.class);
        }
        verify(zones).findByFarm_IdOrderByCodeAsc(1L);
        verify(zones, never()).findAll();
        verify(care).findByZone_Farm_IdOrderByPerformedAtDesc(1L);
        verify(care, never()).findAll();
        verify(care, never()).save(any());
    }
}

