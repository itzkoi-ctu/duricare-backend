package ctu.project.DuriCare.device.iotlab;

import java.util.*;

import ctu.project.DuriCare.auth.*;
import ctu.project.DuriCare.device.repository.*;
import org.junit.jupiter.api.*;
import org.springframework.transaction.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static ctu.project.DuriCare.device.iotlab.IotLabTestSupport.*;

class IotLabMappingServiceTest {
    final IotLabStreamMappingRepository mappings = mock(IotLabStreamMappingRepository.class);
    final ZoneRepository zones = mock(ZoneRepository.class);
    final SensorRepository sensors = mock(SensorRepository.class);
    final CurrentUserContext users = mock(CurrentUserContext.class);
    final IotLabClient client = mock(IotLabClient.class);
    final PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
    final IotLabExecutionGate gate = new IotLabExecutionGate();
    final Map<Long, IotLabMappingProgress> states = new HashMap<>();
    final IotLabMappingProgressRepository progress = progressRepository(states);
    final UserRepository accounts = mock(UserRepository.class);
    final MutableClock clock = new MutableClock();
    final IotLabProperties properties = properties("http://TEST.invalid");
    final IIotLabRunLogService runLog = mock(IIotLabRunLogService.class);
    final IotLabMappingService service = new IotLabMappingService(mappings, zones, sensors, users, client, gate, tx, progress, properties, clock, accounts, runLog);

    @BeforeEach
    void setup() {
        when(users.getCurrentUser()).thenReturn(new CurrentUserContext.Identity("TEST-admin", Role.ADMIN, null, false));
        when(tx.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        when(mappings.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void validationGroupsByStationAndReportsMatchMismatchAndMissingWithoutWrites() {
        var a = mapping(104);
        var b = mapping(105);
        b.setExpectedSensorId(999L);
        var c = mapping(95);
        when(mappings.findAllByOrderByStreamIdAsc()).thenReturn(List.of(a, b, c));
        when(client.fetchStation(22)).thenReturn(List.of(new IotLabClient.StationStream(104, 1), new IotLabClient.StationStream(105, 4)));
        assertThat(service.validate()).extracting(IotLabMappingService.Validation::outcome).containsExactly("MATCH", "SENSOR_MISMATCH", "STREAM_NOT_FOUND");
        verify(client, times(1)).fetchStation(22);
        verify(mappings, never()).saveAndFlush(any());
        verify(mappings, never()).delete(any());
        verify(users).assertFarmAccess(null);
        verify(users, never()).assertZoneIdAccess(any());
    }

    @Test
    void validationReportsStationMissingAndSanitizesNetworkFailures() {
        var a = mapping(104);
        var b = mapping(105);
        b.setStationId(23L);
        when(mappings.findAllByOrderByStreamIdAsc()).thenReturn(List.of(a, b));
        when(client.fetchStation(22)).thenThrow(new IotLabException("STATION_NOT_FOUND"));
        when(client.fetchStation(23)).thenThrow(new IllegalStateException("TEST-secret-token"));
        var result = service.validate();
        assertThat(result).extracting(IotLabMappingService.Validation::outcome).containsExactly("STATION_NOT_FOUND", "LOCAL_PROCESSING_FAILURE");
        assertThat(result.toString()).doesNotContain("TEST-secret");
    }

    @Test
    void rejectsDuplicateStreamAndInvalidZoneSensor() {
        var request = new IotLabMappingService.MappingRequest(null, 104L, 22L, 1L, ctu.project.DuriCare.device.enums.SensorType.TEMPERATURE, 1L, "°C", true);
        when(mappings.existsByStreamIdAndIdNot(104L, -1L)).thenReturn(true);
        assertThatThrownBy(() -> service.put(request)).isInstanceOf(org.springframework.web.server.ResponseStatusException.class).hasMessageContaining("409");
        when(mappings.existsByStreamIdAndIdNot(104L, -1L)).thenReturn(false);
        when(zones.findById(1L)).thenReturn(Optional.of(mapping(104).getZone()));
        when(sensors.findByZoneCodeAndType(any(), any())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.put(request)).hasMessageContaining("Zone sensor does not exist");
        verify(mappings, never()).saveAndFlush(any());
    }

    @Test
    void ownerDeniedAtServiceBoundaryBeforeRepositoryAccess() {
        when(users.getCurrentUser()).thenReturn(new CurrentUserContext.Identity("TEST-owner", Role.OWNER, 1L, false));
        assertThatThrownBy(service::list).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(service::validate).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(mappings, client, zones, sensors);
    }

    @Test
    void updateRevalidatesReferencesAndResetsPendingWindowWhenUnitChanges() {
        var m = mapping(104);
        m.setPendingFrom(NOW.minusSeconds(60));
        m.setPendingTo(NOW);
        m.setPendingEnd(NOW);
        m.setLastResultTime(NOW);
        m.setLastSuccessAt(NOW);
        when(mappings.findById(104L)).thenReturn(Optional.of(m));
        when(zones.findById(1L)).thenReturn(Optional.of(m.getZone()));
        when(sensors.findByZoneCodeAndType(any(), any())).thenReturn(Optional.of(new ctu.project.DuriCare.device.entity.Sensor()));
        var result = service.put(new IotLabMappingService.MappingRequest(104L, 104L, 22L, 1L, m.getSensorType(), 1L, "KPa", true));
        assertThat(result.expectedUnit()).isEqualTo("KPa");
        assertThat(result.pendingFrom()).isNull();
        assertThat(result.lastResultTime()).isNull();
        verify(users, times(2)).assertZoneIdAccess(1L);
        verify(tx).commit(any());
    }

    @Test
    void deleteChecksZoneAccessBeforeRemovingMapping() {
        var m = mapping(104);
        when(mappings.findById(104L)).thenReturn(Optional.of(m));
        service.delete(104L);
        var order = inOrder(users, mappings);
        order.verify(mappings).findById(104L);
        order.verify(users).assertZoneIdAccess(1L);
        order.verify(mappings).delete(m);
    }

    @Test
    void resetProgressClearsPendingAndBlockPreservesReadingsCheckpointAndAuditsAdminId() {
        var m = mapping(104);
        m.setPendingFrom(NOW.minusSeconds(60)); m.setPendingTo(NOW); m.setPendingEnd(NOW);
        m.setLastResultTime(NOW.minusSeconds(10)); m.setLastError("RESPONSE_OUTSIDE_WINDOW");
        var s = IotLabMappingProgress.fresh(104L);
        s.setBlockedSince(NOW); s.setConsecutiveFailures(3); states.put(104L, s);
        when(mappings.findById(104L)).thenReturn(Optional.of(m));
        var admin = new User(); admin.setId(7L); admin.setRole(Role.ADMIN); admin.setEnabled(true);
        when(accounts.findByEmail("TEST-admin")).thenReturn(Optional.of(admin));
        var logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(IotLabMappingService.class);
        var appender = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        appender.start(); logger.addAppender(appender);
        try {
            var result = service.resetProgress(104L, new IotLabMappingService.ResetProgressRequest(NOW.minusSeconds(86400)));
            assertThat(result.pendingFrom()).isNull(); assertThat(result.pendingTo()).isNull(); assertThat(result.pendingEnd()).isNull();
            assertThat(result.lastError()).isNull(); assertThat(result.lastErrorDetail()).isNull();
            assertThat(result.blockedSince()).isNull(); assertThat(result.consecutiveFailures()).isZero();
            assertThat(result.restartFrom()).isEqualTo(NOW.minusSeconds(86400));
            assertThat(result.lastResultTime()).isEqualTo(NOW.minusSeconds(10));
            verify(users).assertZoneIdAccess(1L);
            verify(tx).commit(any());
            verify(runLog).recordReset(NOW, NOW, 104L);
            assertThat(appender.list.stream().map(e -> e.getFormattedMessage()).filter(s1 -> s1.contains("reset-progress")))
                    .containsExactly("IoT Lab reset-progress adminId=7 mappingId=104 from=2026-10-10T12:00:00.000Z");
            verify(mappings, never()).delete(any());
        } finally { logger.detachAppender(appender); appender.stop(); }
    }

    @Test
    void resetProgressValidatesFutureTooOldAndBusyAndOwner() throws Exception {
        assertThatThrownBy(() -> service.resetProgress(104L, new IotLabMappingService.ResetProgressRequest(NOW.plusSeconds(1))))
                .hasMessageContaining("from must be");
        assertThatThrownBy(() -> service.resetProgress(104L, new IotLabMappingService.ResetProgressRequest(NOW.minusSeconds(31 * 86400))))
                .hasMessageContaining("from must be");
        var entered = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        var pool = java.util.concurrent.Executors.newSingleThreadExecutor();
        var held = pool.submit(() -> {
            gate.enter(); entered.countDown();
            try { release.await(5, java.util.concurrent.TimeUnit.SECONDS); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            finally { gate.leave(); }
        });
        try {
            assertThat(entered.await(3, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            assertThatThrownBy(() -> service.resetProgress(104L, null)).hasMessageContaining("409");
        } finally { release.countDown(); held.get(); pool.shutdownNow(); }
        when(users.getCurrentUser()).thenReturn(new CurrentUserContext.Identity("TEST-owner", Role.OWNER, 1L, false));
        assertThatThrownBy(() -> service.resetProgress(104L, null)).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(mappings, accounts);
    }

    @Test
    void resetWithoutFromUsesDefaultBackfillAndStatusShowsStaleOnlyWhenEnabled() {
        var m = mapping(104); m.setLastResultTime(NOW.minusSeconds(121 * 60));
        when(mappings.findById(104L)).thenReturn(Optional.of(m));
        when(mappings.findAllByOrderByStreamIdAsc()).thenReturn(List.of(m));
        var admin = new User(); admin.setId(7L); admin.setRole(Role.ADMIN);
        when(accounts.findByEmail("TEST-admin")).thenReturn(Optional.of(admin));
        assertThat(service.resetProgress(104L, null).restartFrom()).isEqualTo(NOW.minusSeconds(3 * 86400));
        assertThat(service.list().get(0).stale()).isTrue();
        m.setEnabled(false);
        assertThat(service.list().get(0).stale()).isFalse();
        m.setEnabled(true); m.setLastResultTime(NOW.minusSeconds(120 * 60));
        assertThat(service.list().get(0).stale()).isFalse();
    }
}
