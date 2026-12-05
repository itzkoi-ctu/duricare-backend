package ctu.project.duricare.telemetry.iotlab;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;

import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.iotlab.client.IotLabClient;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabStreamMapping;
import ctu.project.duricare.telemetry.iotlab.service.IotLabIngestService;
import ctu.project.duricare.telemetry.iotlab.service.IotLabReadingWriter;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;
import ctu.project.duricare.telemetry.repository.SensorRepository;

import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.NOW;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.client;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.mapping;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.row;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.filter;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyDouble;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class IotLabIngestServiceTest {
    @Test
    void unitlessPhRequiresNoneAndMgKgMismatchIsSkippedByWriter() {
        mapping.setExpectedUnit(null);
        assertThat(service.ingest(mapping, List.of(row("TEST-bare", "9", NOW))).stats().skippedUnit()).isEqualTo(1);
        mapping.setExpectedUnit("pH");
        assertThat(service.ingest(mapping, List.of(row("TEST-bare", "9", NOW))).stats().skippedUnit()).isEqualTo(1);
        mapping.setExpectedUnit("NONE");
        assertThat(service.ingest(mapping, List.of(row("TEST-ph", "9", NOW))).stats().inserted()).isEqualTo(1);
        mapping.setExpectedUnit("mg/kg");
        var result = service.ingest(mapping,
                List.of(row("TEST-n", "155 mg/kg", NOW), row("TEST-wrong", "155 g/kg", NOW)));
        assertThat(result.stats().inserted()).isEqualTo(1);
        assertThat(result.stats().skippedUnit()).isEqualTo(1);
        verify(writer).insert(sensor, "TEST-ph", 9, NOW);
        verify(writer).insert(sensor, "TEST-n", 155, NOW);
        verify(writer, never()).insert(eq(sensor), eq("TEST-wrong"), anyDouble(), any());
    }

    final SensorReadingRepository readings = mock(SensorReadingRepository.class);
    final SensorRepository sensors = mock(SensorRepository.class);
    final IotLabReadingWriter writer = mock(IotLabReadingWriter.class);
    final Sensor sensor = new Sensor();
    final IotLabStreamMapping mapping = mapping(104);
    final IotLabIngestService service = new IotLabIngestService(readings, sensors, writer);

    @BeforeEach
    void setup() {
        when(sensors.findByZoneCodeAndType(mapping.getZone().getCode(), mapping.getSensorType()))
                .thenReturn(Optional.of(sensor));
    }

    @Test
    void firstRunInsertsSecondIdenticalRunInsertsZeroAndSortsTiesDeterministically() {
        Set<String> saved = new HashSet<>();
        when(readings.existsBySourceAndExternalId(eq("IOTLAB"), anyString()))
                .thenAnswer(i -> saved.contains(i.getArgument(1)));
        doAnswer(i -> {
            saved.add(i.getArgument(1));
            return null;
        }).when(writer).insert(any(), anyString(), anyDouble(), any());
        var rows = List.of(row("TEST-z", "26.4 °C", NOW), row("TEST-b", "27 °C", NOW.minusSeconds(60)),
                row("TEST-a", "28 °C", NOW.minusSeconds(60)));
        assertThat(service.ingest(mapping, rows).stats().inserted()).isEqualTo(3);
        var order = inOrder(writer);
        order.verify(writer).insert(sensor, "TEST-a", 28, NOW.minusSeconds(60));
        order.verify(writer).insert(sensor, "TEST-b", 27, NOW.minusSeconds(60));
        order.verify(writer).insert(sensor, "TEST-z", 26.4, NOW);
        var second = service.ingest(mapping, rows);
        assertThat(second.stats().inserted()).isZero();
        assertThat(second.stats().duplicates()).isEqualTo(3);
        assertThat(second.maxResultTime()).isEqualTo(NOW);
    }

    @Test
    void countsUnitNonNumericMalformedTimestampMissingIdUnmappedAndDuplicates() {
        var good = row("TEST-a", "26.4 °C", NOW);
        var rows = List.of(good, good, row("TEST-unit", "1 Pa", NOW), row("TEST-wind", "Southeast", NOW),
                new IotLabClient.Observation("104", "TEST-time", "26.4 °C", "bad"), row("", "1 °C", NOW),
                new IotLabClient.Observation("105", "TEST-other", "1 °C", NOW.toString()),
                row("TEST-malformed", "1.2.3 °C", NOW));
        var stats = service.ingest(mapping, rows).stats();
        assertThat(stats.inserted()).isEqualTo(1);
        assertThat(stats.duplicates()).isEqualTo(1);
        assertThat(stats.skippedUnit()).isEqualTo(1);
        assertThat(stats.skippedNonNumeric()).isEqualTo(1);
        assertThat(stats.skippedMalformed()).isEqualTo(3);
        assertThat(stats.skippedUnmapped()).isEqualTo(1);
    }

    @Test
    void duplicateConstraintRaceDoesNotPoisonNextInsert() {
        when(readings.existsBySourceAndExternalId("IOTLAB", "TEST-race")).thenReturn(false, true);
        doThrow(new DataIntegrityViolationException("synthetic race")).when(writer).insert(sensor, "TEST-race", 1, NOW);
        var stats = service
                .ingest(mapping, List.of(row("TEST-race", "1 °C", NOW), row("TEST-next", "2 °C", NOW.plusSeconds(1))))
                .stats();
        assertThat(stats.duplicates()).isEqualTo(1);
        assertThat(stats.inserted()).isEqualTo(1);
        assertThat(stats.errors()).isZero();
        verify(writer).insert(sensor, "TEST-next", 2, NOW.plusSeconds(1));
    }

    @Test
    void otherPersistenceFailureIsCountedAndSubsequentRowsContinue() {
        doThrow(new DataIntegrityViolationException("synthetic missing FK")).when(writer).insert(sensor, "TEST-error",
                1, NOW);
        var stats = service
                .ingest(mapping, List.of(row("TEST-error", "1 °C", NOW), row("TEST-next", "2 °C", NOW.plusSeconds(1))))
                .stats();
        assertThat(stats.errors()).isEqualTo(1);
        assertThat(stats.inserted()).isEqualTo(1);
        assertThat(stats.duplicates()).isZero();
    }

    @Test
    void nullExpectedUnitAcceptsNumericAndWarnsOnlyOncePerMapping() {
        mapping.setExpectedUnit(null);
        var logger = (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(IotLabIngestService.class);
        var logs = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        logs.start();
        logger.addAppender(logs);
        try {
            service.ingest(mapping, List.of(row("TEST-a", "1 kPa", NOW)));
            service.ingest(mapping, List.of(row("TEST-b", "2 Pa", NOW)));
            assertThat(logs.list.stream().filter(e -> e.getFormattedMessage().contains("unverified unit")).count())
                    .isEqualTo(1);
        } finally {
            logger.detachAppender(logs);
        }
        verify(writer).insert(sensor, "TEST-a", 1, NOW);
        verify(writer).insert(sensor, "TEST-b", 2, NOW);
    }
}
