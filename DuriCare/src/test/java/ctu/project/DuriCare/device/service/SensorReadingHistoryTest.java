package ctu.project.DuriCare.device.service;

import ctu.project.DuriCare.config.ApiHistoryLimits;
import ctu.project.DuriCare.device.entity.*;
import ctu.project.DuriCare.device.enums.SensorType;
import ctu.project.DuriCare.device.exception.ResourceNotFoundException;
import ctu.project.DuriCare.device.repository.*;
import org.junit.jupiter.api.*;
import org.springframework.data.domain.Pageable;
import org.springframework.web.server.ResponseStatusException;

import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SensorReadingHistoryTest {
    final SensorRepository sensors = mock(SensorRepository.class);
    final SensorReadingRepository readings = mock(SensorReadingRepository.class);
    final ZoneRepository zones = mock(ZoneRepository.class);
    final SensorReadingQueryService service = new SensorReadingQueryService(sensors, readings, zones,
            new ApiHistoryLimits(30, 2, 2, 2));
    final Instant from = Instant.parse("2026-10-01T00:00:00Z");
    final SensorType type = SensorType.TEMPERATURE;

    @BeforeEach
    void setup() {
        when(zones.findByCode("TEST-zone")).thenReturn(Optional.of(Zone.builder().code("TEST-zone").build()));
    }

    @Test
    void reversedAndOverlongRangesFailBeforeLoadingReadings() {
        assertBadRange(from, from.minusNanos(1), "from must be before or equal to to.");
        assertBadRange(from, from.plus(Duration.ofDays(30)).plusNanos(1), "Sensor history range must not exceed 30 days.");
        verifyNoInteractions(readings);
    }

    @Test
    void equalAndExactMaximumRangesRemainInclusiveAndUseDatabasePages() {
        service.getReadings("TEST-zone", type, from, from);
        service.getReadings("TEST-zone", type, from, from.plus(Duration.ofDays(30)));
        verify(readings).findApiHistoryBetween(eq("TEST-zone"), eq(type), eq(from), eq(from), argThat(this::sentinelPage));
        verify(readings).findApiHistoryBetween(eq("TEST-zone"), eq(type), eq(from), eq(from.plus(Duration.ofDays(30))), argThat(this::sentinelPage));
        verifyNoMoreInteractions(readings);
    }

    @Test
    void independentlyOptionalBoundsRemainOpenAndEveryBranchIsDatabaseBounded() {
        service.getReadings("TEST-zone", type, null, null);
        service.getReadings("TEST-zone", type, from, null);
        service.getReadings("TEST-zone", type, null, from);
        verify(readings).findApiHistory(eq("TEST-zone"), eq(type), argThat(this::sentinelPage));
        verify(readings).findApiHistoryFrom(eq("TEST-zone"), eq(type), eq(from), argThat(this::sentinelPage));
        verify(readings).findApiHistoryTo(eq("TEST-zone"), eq(type), eq(from), argThat(this::sentinelPage));
        verifyNoMoreInteractions(readings);
    }

    @Test
    void fullArrayAtCapKeepsChronologyFieldsAndNullOrIotlabProvenance() {
        var first = row(1, null);
        var second = row(2, "IOTLAB");
        when(readings.findApiHistory(anyString(), eq(type), any())).thenReturn(List.of(first, second));
        var result = service.getReadings("TEST-zone", type, null, null);
        assertThat(result).hasSize(2);
        assertThat(result).extracting(r -> r.id()).containsExactly(1L, 2L);
        assertThat(result).extracting(r -> r.source()).containsExactly(null, "IOTLAB");
        assertThat(result.get(0).recordAt()).isEqualTo(first.getRecordAt());
        assertThat(result.get(0).sensorId()).isEqualTo(7L);
        assertThat(result.get(0).value()).isEqualTo(27.0);
    }

    @Test
    void sentinelRejectsEveryQueryFormInsteadOfReturningPartialHistory() {
        var overflow = List.of(row(1, null), row(2, "IOTLAB"), row(3, null));
        when(readings.findApiHistory(anyString(), eq(type), any())).thenReturn(overflow);
        when(readings.findApiHistoryFrom(anyString(), eq(type), any(), any())).thenReturn(overflow);
        when(readings.findApiHistoryTo(anyString(), eq(type), any(), any())).thenReturn(overflow);
        when(readings.findApiHistoryBetween(anyString(), eq(type), any(), any(), any())).thenReturn(overflow);
        for (Instant[] bounds : List.of(new Instant[]{null, null}, new Instant[]{from, null},
                new Instant[]{null, from}, new Instant[]{from, from.plusSeconds(10)})) {
            assertThatThrownBy(() -> service.getReadings("TEST-zone", type, bounds[0], bounds[1]))
                    .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                        assertThat(e.getStatusCode().value()).isEqualTo(400);
                        assertThat(e.getReason()).isEqualTo("Sensor history exceeds 2 readings; request a smaller time range.");
                    });
        }
    }

    @Test
    void configuredDayLimitChangesValidationAndMissingZoneKeeps404Precedence() {
        var custom = new SensorReadingQueryService(sensors, readings, zones, new ApiHistoryLimits(1, 2, 2, 2));
        assertThatThrownBy(() -> custom.getReadings("TEST-zone", type, from, from.plusSeconds(86401)))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getReason()).isEqualTo("Sensor history range must not exceed 1 days."));
        assertThatThrownBy(() -> service.getReadings("missing", type, from, from.minusSeconds(1)))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(readings);
    }

    private boolean sentinelPage(Pageable page) {
        return page.getOffset() == 0 && page.getPageSize() == 3;
    }

    private void assertBadRange(Instant start, Instant end, String message) {
        assertThatThrownBy(() -> service.getReadings("TEST-zone", type, start, end))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e.getStatusCode().value()).isEqualTo(400);
                    assertThat(e.getReason()).isEqualTo(message);
                });
    }

    private SensorReading row(long id, String source) {
        var sensor = new Sensor();
        sensor.setId(7L);
        var reading = new SensorReading();
        reading.setId(id);
        reading.setSensor(sensor);
        reading.setValue(27.0);
        reading.setRecordAt(from.plusSeconds(id));
        reading.setSource(source);
        return reading;
    }
}
