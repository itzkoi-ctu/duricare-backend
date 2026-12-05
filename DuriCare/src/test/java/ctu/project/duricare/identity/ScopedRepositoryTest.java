package ctu.project.duricare.identity;

import java.util.Optional;

import jakarta.persistence.EntityManagerFactory;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;

import ctu.project.duricare.alerting.entity.AlertSource;
import ctu.project.duricare.alerting.repository.AlertRepository;
import ctu.project.duricare.care.dto.CareLogRequest;
import ctu.project.duricare.care.repository.CareLogRepository;
import ctu.project.duricare.care.service.CareLogService;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.entity.Tree;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.layout.config.FarmVisualSettings;
import ctu.project.duricare.farm.repository.FarmRepository;
import ctu.project.duricare.farm.repository.TreeRepository;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.farm.service.FarmZoneScopeLookupAdapter;
import ctu.project.duricare.farm.service.ZoneService;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.overview.repository.OverviewDatabaseReader;
import ctu.project.duricare.overview.service.OverviewService;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabMappingProgressRepository;
import ctu.project.duricare.telemetry.policy.ThresholdPolicy;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;
import ctu.project.duricare.telemetry.repository.SensorRepository;
import ctu.project.duricare.weather.service.WeatherService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ScopedRepositoryTest {
    final ZoneRepository zones = mock(ZoneRepository.class);
    final CurrentUserContext users = new CurrentUserContext(new FarmZoneScopeLookupAdapter(zones));
    final FarmRepository farms = mock(FarmRepository.class);
    final TreeRepository trees = mock(TreeRepository.class);
    final SensorRepository sensors = mock(SensorRepository.class);
    final SensorReadingRepository readings = mock(SensorReadingRepository.class);
    final AlertRepository alerts = mock(AlertRepository.class);
    final IotLabMappingProgressRepository mappingProgress = mock(IotLabMappingProgressRepository.class);
    final WeatherService weather = mock(WeatherService.class);

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void overviewScopesEveryQueryIncludingTrendsAndInsight() {
        when(farms.findById(1L)).thenReturn(Optional.of(Farm.builder().id(1L).name("Own farm").build()));
        try (var scope = users
                .withIdentity(new CurrentUserContext.Identity("owner@test.invalid", Role.OWNER, 1L, false))) {
            var result = new OverviewService(new OverviewDatabaseReader(zones, farms, trees, sensors, readings, alerts,
                    new ThresholdPolicy(), users, mappingProgress), weather, mock(EntityManagerFactory.class))
                    .getOverview(1L, 24);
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
        try (var scope = users
                .withIdentity(new CurrentUserContext.Identity("owner@test.invalid", Role.OWNER, 1L, false))) {
            assertThatThrownBy(
                    () -> new OverviewService(
                            new OverviewDatabaseReader(zones, farms, trees, sensors, readings, alerts,
                                    new ThresholdPolicy(), users, mappingProgress),
                            weather, mock(EntityManagerFactory.class)).getOverview(2L, 24))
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
        try (var scope = users
                .withIdentity(new CurrentUserContext.Identity("owner@test.invalid", Role.OWNER, 1L, false))) {
            new ZoneService(zones, farms, trees, sensors, users, new FarmVisualSettings(false)).getAll();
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
