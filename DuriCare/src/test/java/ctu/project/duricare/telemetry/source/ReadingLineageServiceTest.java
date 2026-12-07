package ctu.project.duricare.telemetry.source;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.LongStream;

import org.junit.jupiter.api.Test;
import ctu.project.duricare.telemetry.dto.MetricStatus;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.dto.SoilMetricResponse;
import ctu.project.duricare.overview.dto.MetricResponse;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.policy.ThresholdPolicy;
import ctu.project.duricare.telemetry.service.SoilProfileProjection;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.dto.PublicReadingLineage;
import ctu.project.duricare.telemetry.source.repository.ReadingLineageRepository;
import ctu.project.duricare.telemetry.source.service.ReadingLineageService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.anyList;

class ReadingLineageServiceTest {
    private final ReadingLineageRepository repository = mock(ReadingLineageRepository.class);
    private final ReadingLineageService service = new ReadingLineageService(new SourceIdentityProperties(true, false),
            repository);

    static SensorReading reading(long id) {
        var sensor = new Sensor();
        sensor.setId(3L);
        sensor.setType(SensorType.SOIL_PH);
        sensor.setUnit("NONE");
        var r = new SensorReading();
        r.setId(id);
        r.setSensor(sensor);
        r.setValue(6.2);
        r.setRecordAt(Instant.parse("2026-12-07T03:00:00Z"));
        r.setSourceStreamId(5L);
        r.setSourceAssignmentId(6L);
        r.setTimeBasis("SERVER_RECEIVED_TIME");
        r.setIdentityAssurance("ROUTING_ONLY");
        r.setDataBasis("SYNTHETIC_TEST");
        return r;
    }

    @Test
    void metadataOffAndLegacyRowsMakeNoLookup() {
        new ReadingLineageService(new SourceIdentityProperties(false, false), repository).labels(List.of(reading(1)));
        var legacy = reading(2);
        legacy.setSourceAssignmentId(null);
        service.labels(List.of(legacy));
        assertThat(service.labels(List.of())).isEmpty();
        verifyNoInteractions(repository);
    }

    @Test
    void batchesExactDistinctReadingIdsNotOneQueryPerSensor() {
        var rows = LongStream.rangeClosed(1, 520).mapToObj(ReadingLineageServiceTest::reading).toList();
        service.labels(rows);
        verify(repository, times(2)).findPublicLabels(anyList());
        verify(repository).findPublicLabels(rows.subList(0, 512).stream().map(SensorReading::getId).toList());
    }

    @Test
    void matchingRejectsWrongReadingStreamOrAssignmentAndNeverUsesTimestamp() {
        var r = reading(1);
        assertThat(ReadingLineageService.matching(r, Map.of(1L, new PublicReadingLineage(2L, 5L, 6L, "new", "new"))))
                .isNull();
        assertThat(ReadingLineageService.matching(r, Map.of(2L, new PublicReadingLineage(2L, 5L, 6L, "new", "new"))))
                .isNull();
        assertThat(ReadingLineageService.matching(r, Map.of(1L, new PublicReadingLineage(1L, 99L, 6L, "new", "new"))))
                .isNull();
        assertThat(ReadingLineageService.matching(r, Map.of(1L, new PublicReadingLineage(1L, 5L, 99L, "new", "new"))))
                .isNull();
    }

    @Test
    void rejectsRepositoryRowsOutsideRequestedBatch() {
        when(repository.findPublicLabels(List.of(1L)))
                .thenReturn(List.of(new PublicReadingLineage(999L, 5L, 6L, "foreign", "foreign")));
        assertThat(service.labels(List.of(reading(1)))).isEmpty();
    }

    @Test
    void soilPreservesExactValueUnitStatusAndLineageEvenWhenStale() {
        var r = reading(1);
        var labels = Map.of(1L, new PublicReadingLineage(1L, 5L, 6L, "TEST provider", "SOIL_PH #5"));
        var result = SoilProfileProjection.metric(r.getSensor(), r, null, r.getRecordAt().plusSeconds(7200), 60,
                new ThresholdPolicy(), labels);
        assertThat(result.value()).isEqualTo(6.2);
        assertThat(result.unit()).isNull();
        assertThat(result.status()).isEqualTo(MetricStatus.NO_SIGNAL);
        assertThat(result.sourceAssignmentId()).isEqualTo(6L);
        assertThat(result.publicProviderLabel()).isEqualTo("TEST provider");
        assertThat(result.timeBasis()).isEqualTo("SERVER_RECEIVED_TIME");
        assertThat(result.dataBasis()).isEqualTo("SYNTHETIC_TEST");
    }

    @Test
    void unknownLabelsDoNotHideRawIdsOrPretendVerifiedIdentity() {
        var r = reading(1);
        var result = SoilProfileProjection.metric(r.getSensor(), r, null, r.getRecordAt(), 60, new ThresholdPolicy());
        assertThat(result.sourceStreamId()).isEqualTo(5L);
        assertThat(result.sourceAssignmentId()).isEqualTo(6L);
        assertThat(result.publicProviderLabel()).isNull();
        assertThat(result.identityAssurance()).isEqualTo("ROUTING_ONLY");
    }

    @Test
    void oldConstructorsPreservePriorDefaults() {
        var metric = new MetricResponse(1d, "C", Instant.EPOCH, MetricStatus.NORMAL, null, null);
        var soil = new SoilMetricResponse(6d, null, Instant.EPOCH, MetricStatus.NO_TARGET, null);
        assertThat(metric.dataBasis()).isEqualTo("UNSPECIFIED");
        assertThat(metric.sourceStreamId()).isNull();
        assertThat(soil.dataBasis()).isEqualTo("UNSPECIFIED");
        assertThat(soil.publicProviderLabel()).isNull();
    }
}
