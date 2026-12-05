package ctu.project.duricare.telemetry.iotlab;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.web.server.ResponseStatusException;

import ctu.project.duricare.alerting.service.HardAlertRuleEngine;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.iotlab.client.IotLabClient;
import ctu.project.duricare.telemetry.iotlab.client.ObservationResultParser;
import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabMappingProgress;
import ctu.project.duricare.telemetry.iotlab.entity.IotLabStreamMapping;
import ctu.project.duricare.telemetry.iotlab.exception.IotLabException;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabMappingProgressRepository;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabStreamMappingRepository;
import ctu.project.duricare.telemetry.iotlab.service.IIotLabRunLogService;
import ctu.project.duricare.telemetry.iotlab.service.IotLabAlertService;
import ctu.project.duricare.telemetry.iotlab.service.IotLabExecutionGate;
import ctu.project.duricare.telemetry.iotlab.service.IotLabIngestService;
import ctu.project.duricare.telemetry.iotlab.service.IotLabMappingService;
import ctu.project.duricare.telemetry.iotlab.service.IotLabReadingWriter;
import ctu.project.duricare.telemetry.iotlab.worker.IotLabPoller;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;
import ctu.project.duricare.telemetry.repository.SensorRepository;

import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.MutableClock;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.NOW;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.client;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.mapping;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.progressRepository;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.properties;
import static ctu.project.duricare.telemetry.iotlab.IotLabTestSupport.row;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.filter;
import static org.assertj.core.api.Assertions.from;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.anyList;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.isNotNull;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.same;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Real poller/ingest/writer/alert-routing code, with in-memory repository doubles and a mocked provider.
 */
class IotLabMultiStationRoutingTest {
    final IotLabProperties properties = properties("http://TEST.invalid");
    final MutableClock clock = new MutableClock();
    final IotLabClient client = mock(IotLabClient.class);
    final IotLabStreamMappingRepository mappings = mock(IotLabStreamMappingRepository.class);
    final SensorRepository sensors = mock(SensorRepository.class);
    final SensorReadingRepository readings = mock(SensorReadingRepository.class);
    final Map<Long, IotLabMappingProgress> states = new HashMap<>();
    final IotLabMappingProgressRepository progress = progressRepository(states);
    final IIotLabRunLogService runLog = mock(IIotLabRunLogService.class);
    final HardAlertRuleEngine hard = mock(HardAlertRuleEngine.class);
    final IotLabExecutionGate gate = new IotLabExecutionGate();
    final List<IotLabStreamMapping> configured = new ArrayList<>();
    final Map<Long, Sensor> localSensors = new LinkedHashMap<>();
    final Map<Long, List<IotLabClient.Observation>> providerRows = new HashMap<>();
    final Map<String, SensorReading> stored = new LinkedHashMap<>();
    final List<Long> requestedStreams = new ArrayList<>();
    long nextReadingId = 1;
    final IotLabIngestService ingest = new IotLabIngestService(readings, sensors, new IotLabReadingWriter(readings));
    final IotLabPoller poller = new IotLabPoller(properties, client, ingest, mappings, gate, clock, progress, runLog,
            new IotLabAlertService(properties, readings, hard, clock));

    @BeforeEach
    void setup() {
        properties.setEvaluateAlerts(true);
        var a = Zone.builder().id(101L).code("ZONE-IOT-01").farm(Farm.builder().id(11L).build()).build();
        var b = Zone.builder().id(202L).code("ZONE-IOT-02").farm(Farm.builder().id(22L).build()).build();
        add(1101, 1001, a, SensorType.TEMPERATURE, 501);
        add(1102, 1001, a, SensorType.HUMIDITY, 502);
        add(2201, 2002, b, SensorType.TEMPERATURE, 503);
        add(2202, 2002, b, SensorType.HUMIDITY, 504);
        when(mappings.findByEnabledTrueOrderByStreamIdAsc())
                .thenAnswer(call -> configured.stream().filter(IotLabStreamMapping::isEnabled).toList());
        when(mappings.findAllByOrderByStreamIdAsc()).thenAnswer(call -> List.copyOf(configured));
        when(mappings.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
        when(sensors.findByZoneCodeAndType(anyString(), any())).thenAnswer(call -> localSensors.values().stream()
                .filter(s -> s.getZone().getCode().equals(call.getArgument(0)) && s.getType() == call.getArgument(1))
                .findFirst());
        when(readings.existsBySourceAndExternalId(anyString(), anyString()))
                .thenAnswer(call -> stored.containsKey(call.getArgument(0) + ":" + call.getArgument(1)));
        when(readings.findBySourceAndExternalId(anyString(), anyString()))
                .thenAnswer(call -> Optional.ofNullable(stored.get(call.getArgument(0) + ":" + call.getArgument(1))));
        when(readings.saveAndFlush(any())).thenAnswer(call -> {
            SensorReading row = call.getArgument(0);
            String key = row.getSource() + ":" + row.getExternalId();
            if (stored.containsKey(key)) {
                throw new DataIntegrityViolationException("TEST-duplicate");
            }
            row.setId(nextReadingId++);
            stored.put(key, row);
            return row;
        });
        when(client.fetchObservations(anyList(), any(), any(), anyInt(), anyInt())).thenAnswer(call -> {
            List<Long> streams = call.getArgument(0);
            assertThat(streams).hasSize(1); // The current provider's per-stream pagination contract.
            long stream = streams.get(0);
            requestedStreams.add(stream);
            Instant from = call.getArgument(1), to = call.getArgument(2);
            int top = call.getArgument(3), skip = call.getArgument(4);
            var rows = providerRows.get(stream).stream().filter(r -> {
                Instant at = ObservationResultParser.timestamp(r.resultTime());
                return !at.isBefore(from) && !at.isAfter(to);
            }).toList();
            return new IotLabClient.Page(rows.size(), rows.stream().skip(skip).limit(top).toList(), null);
        });
    }

    void add(long stream, long station, Zone zone, SensorType type, long sensorId) {
        var m = mapping(stream);
        m.setStationId(station);
        m.setZone(zone);
        m.setSensorType(type);
        m.setExpectedSensorId(7000 + stream);
        m.setExpectedUnit(type == SensorType.TEMPERATURE ? "C" : "%");
        configured.add(m);
        var sensor = new Sensor();
        sensor.setId(sensorId);
        sensor.setZone(zone);
        sensor.setType(type);
        sensor.setUnit(m.getExpectedUnit());
        localSensors.put(sensorId, sensor);
        providerRows.put(stream, List.of(observation(m, "TEST-" + stream, NOW.minusSeconds(stream % 100 + 20))));
    }

    IotLabClient.Observation observation(IotLabStreamMapping m, String id, Instant at) {
        return new IotLabClient.Observation(m.getStreamId().toString(), id,
                (m.getStationId() == 1001 ? "25 " : "35 ") + m.getExpectedUnit(), at.toString());
    }

    Map<String, String> historySnapshot() {
        var result = new LinkedHashMap<String, String>();
        stored.forEach((key, r) -> result.put(key, r.getId() + ":" + r.getSensor().getId() + ":"
                + r.getSensor().getZone().getId() + ":" + r.getValue() + ":" + r.getRecordAt() + ":" + r.getSource()));
        return result;
    }

    @Test
    void twoStationsRouteFourStreamsToTheirOwnSensorsFarmsAndHardAlertContextsAndReplayIsIdempotent() {
        var first = poller.synchronize(1);
        assertThat(first.outcome()).isEqualTo("COMPLETED");
        assertThat(first.statistics().inserted()).isEqualTo(4);
        for (var mapping : configured) {
            var row = stored.get("IOTLAB:TEST-" + mapping.getStreamId());
            assertThat(row.getSensor().getZone()).isSameAs(mapping.getZone());
            assertThat(row.getSensor().getType()).isEqualTo(mapping.getSensorType());
            assertThat(row.getSensor().getZone().getFarm().getId())
                    .isEqualTo(mapping.getStationId() == 1001 ? 11L : 22L);
            assertThat(mapping.getLastResultTime()).isEqualTo(row.getRecordAt());
            assertThat(mapping.getPendingFrom()).isNull();
            verify(hard).check(same(row.getSensor()), same(row));
        }
        var before = historySnapshot();
        var replay = poller.synchronize(1);
        assertThat(replay.statistics().inserted()).isZero();
        assertThat(replay.statistics().duplicates()).isEqualTo(4);
        assertThat(historySnapshot()).isEqualTo(before);
        verify(readings, times(4)).saveAndFlush(any());
    }

    @Test
    void oneStreamFailurePreservesItsCheckpointAndDoesNotCorruptTheOtherStationOrSiblingStream() {
        var failed = configured.get(0);
        Instant checkpoint = NOW.minusSeconds(3600);
        failed.setLastResultTime(checkpoint);
        when(client.fetchObservations(eq(List.of(failed.getStreamId())), any(), any(), anyInt(), anyInt()))
                .thenThrow(new IotLabException("REQUEST_TIMEOUT"));
        var run = poller.synchronize(null);
        assertThat(run.outcome()).isEqualTo("PARTIAL");
        assertThat(failed.getLastResultTime()).isEqualTo(checkpoint);
        assertThat(failed.getPendingFrom()).isEqualTo(checkpoint.minusSeconds(40 * 60));
        assertThat(states.get(failed.getId()).getConsecutiveFailures()).isEqualTo(1);
        for (var healthy : configured.subList(1, 4)) {
            assertThat(healthy.getLastResultTime()).isNotNull();
            assertThat(healthy.getLastError()).isNull();
            assertThat(healthy.getPendingFrom()).isNull();
            assertThat(states.get(healthy.getId()).getConsecutiveFailures()).isZero();
        }
        assertThat(stored).hasSize(3);
    }

    @Test
    void disablingOneMappingStopsOnlyItsAcquisitionAndPreservesEveryHistoricalDestination() {
        poller.synchronize(1);
        var before = historySnapshot();
        var disabled = configured.get(0);
        disabled.setEnabled(false);
        providerRows.put(disabled.getStreamId(), List.of(observation(disabled, "TEST-disabled-new", NOW)));
        var active = configured.get(2);
        providerRows.put(active.getStreamId(), List.of(observation(active, "TEST-active-new", NOW)));
        requestedStreams.clear();
        var next = poller.synchronize(1);
        assertThat(next.statistics().inserted()).isEqualTo(1);
        assertThat(requestedStreams).doesNotContain(disabled.getStreamId()).containsAll(List.of(1102L, 2201L, 2202L));
        assertThat(stored).doesNotContainKey("IOTLAB:TEST-disabled-new");
        assertThat(historySnapshot()).containsAllEntriesOf(before);
        assertThat(stored.get("IOTLAB:TEST-active-new").getSensor().getZone()).isSameAs(active.getZone());
    }

    @Test
    void singlePageBudgetRotatesAcrossEveryActiveStreamWithoutChangingUnattemptedCheckpoint() {
        properties.setMaxPagesPerRun(1);
        for (int run = 0; run < 4; run++) {
            poller.synchronize(1);
            assertThat(requestedStreams).hasSize(run + 1);
            if (run == 0) {
                assertThat(configured.get(3).getLastResultTime()).isNull();
                assertThat(states.get(configured.get(3).getId()).getConsecutiveFailures()).isZero();
            }
        }
        assertThat(requestedStreams).containsExactly(1101L, 1102L, 2201L, 2202L);
        assertThat(stored).hasSize(4);
    }

    @Test
    void globalExternalIdDedupDoesNotMoveAnExistingObservationToAnotherStationOrZone() {
        var a = configured.get(0);
        var b = configured.get(2);
        ingest.ingest(a, List.of(observation(a, "TEST-shared-external-id", NOW.minusSeconds(10))));
        var before = historySnapshot();
        var duplicate = ingest.ingest(b, List.of(observation(b, "TEST-shared-external-id", NOW)));
        assertThat(duplicate.stats().duplicates()).isEqualTo(1);
        assertThat(duplicate.stats().inserted()).isZero();
        new IotLabAlertService(properties, readings, hard, clock).evaluate(b, duplicate.newestSavedExternalId());
        verifyNoInteractions(hard);
        assertThat(historySnapshot()).isEqualTo(before);
    }

    @Test
    void reassignmentRoutesOnlyNewIdsAndNeverRewritesPriorHistory() {
        var a = configured.get(0);
        ingest.ingest(a, providerRows.get(a.getStreamId()));
        var before = historySnapshot();
        a.setZone(configured.get(2).getZone());
        ingest.ingest(a,
                List.of(providerRows.get(a.getStreamId()).get(0), observation(a, "TEST-after-reassignment", NOW)));
        assertThat(historySnapshot()).containsAllEntriesOf(before);
        assertThat(stored.get("IOTLAB:TEST-after-reassignment").getSensor().getZone().getCode())
                .isEqualTo("ZONE-IOT-02");
    }

    IotLabMappingService mappingService() {
        var users = mock(CurrentUserContext.class);
        when(users.getCurrentUser()).thenReturn(new CurrentUserContext.Identity("TEST-admin", Role.ADMIN, null, false));
        var tx = mock(PlatformTransactionManager.class);
        when(tx.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        return new IotLabMappingService(mappings, mock(ZoneRepository.class), sensors, users, client, gate, tx,
                progress, properties, clock, mock(UserRepository.class), runLog);
    }

    @Test
    void explicitMetadataValidationKeepsEachStationsStreamAndExpectedSensorIdentitySeparate() {
        for (long station : List.of(1001L, 2002L)) {
            when(client.fetchStation(station)).thenReturn(configured.stream().filter(m -> m.getStationId() == station)
                    .map(m -> new IotLabClient.StationStream(m.getStreamId(), m.getExpectedSensorId())).toList());
        }
        var result = mappingService().validate();
        assertThat(result).hasSize(4).allSatisfy(v -> {
            assertThat(v.outcome()).isEqualTo("MATCH");
            assertThat(v.actualSensorId()).isEqualTo(v.expectedSensorId());
            assertThat(v.stationId()).isEqualTo(v.streamId() < 2000 ? 1001L : 2002L);
        });
        verify(client, times(1)).fetchStation(1001);
        verify(client, times(1)).fetchStation(2002);
        verify(mappings, never()).saveAndFlush(any());
    }

    @Test
    void sameStreamCannotBeConfiguredWithAConflictingStationAndDestination() {
        when(mappings.existsByStreamIdAndIdNot(1101L, -1L)).thenReturn(true);
        var request = new IotLabMappingService.MappingRequest(null, 1101L, 2002L, 202L, SensorType.TEMPERATURE, 8101L,
                "C", true);
        assertThatThrownBy(() -> mappingService().put(request)).isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("409");
        verify(mappings, never()).saveAndFlush(any());
        verifyNoInteractions(readings);
    }
}
