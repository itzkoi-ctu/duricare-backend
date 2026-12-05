package ctu.project.duricare.telemetry.analytics;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.telemetry.analytics.config.MoistureTrendProperties;
import ctu.project.duricare.telemetry.analytics.dto.MoistureTrendResult;
import ctu.project.duricare.telemetry.analytics.service.MoistureTrendAnalyzer;
import ctu.project.duricare.telemetry.policy.ThresholdPolicy;

import static ctu.project.duricare.telemetry.analytics.dto.MoistureTrendResult.Confidence;
import static ctu.project.duricare.telemetry.analytics.dto.MoistureTrendResult.State;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.filter;
import static org.assertj.core.api.Assertions.within;

class MoistureTrendAnalyzerTest {
    static final Instant NOW = Instant.parse("2026-10-07T00:00:00Z");
    final MoistureTrendProperties config = hourlyProperties();
    final MoistureTrendAnalyzer analyzer = new MoistureTrendAnalyzer(config, Clock.fixed(NOW, ZoneOffset.UTC));

    static MoistureTrendProperties hourlyProperties() {
        var config = new MoistureTrendProperties();
        config.setExpectedIntervalMinutes(60); // Existing synthetic fixtures report hourly.
        return config;
    }

    static List<MoistureTrendAnalyzer.Reading> linear(int span, double end, double slope) {
        var rows = new ArrayList<MoistureTrendAnalyzer.Reading>();
        for (int i = -span; i <= 0; i++) {
            rows.add(new MoistureTrendAnalyzer.Reading(NOW.plusSeconds(i * 3600L), end + slope * i));
        }
        return rows;
    }

    MoistureTrendResult run(List<MoistureTrendAnalyzer.Reading> rows) {
        return analyzer.analyze(rows, 60.0, 80.0, GrowthStage.PHAT_TRIEN_TRAI, null);
    }

    void noProjection(MoistureTrendResult r) {
        assertThat(r.state()).isEqualTo(State.INSUFFICIENT_DATA);
        assertThat(r.confidence()).isEqualTo(Confidence.INSUFFICIENT_DATA);
        assertThat(r.hoursToLower()).isNull();
        assertThat(r.projectedAt()).isNull();
        assertThat(r.slopePerHour()).isNull();
        assertThat(r.r2()).isNull();
    }

    @Test
    void cleanLinearDryingUsesFixedClockAndExactCrossing() {
        var r = run(linear(48, 66, -.5));
        assertThat(r.slopePerHour()).isEqualTo(-.5);
        assertThat(r.r2()).isEqualTo(1);
        assertThat(r.hoursToLower()).isEqualTo(12);
        assertThat(r.projectedAt()).isEqualTo(NOW.plusSeconds(12 * 3600));
        assertThat(r.confidence()).isEqualTo(Confidence.HIGH);
        assertThat(r.pointsUsed()).isEqualTo(49);
        assertThat(r.dataQuality().coverage()).isEqualTo(1);
        assertThat(r.asOf()).isEqualTo(NOW);
    }

    @Test
    void wateringInMiddleFitsOnlyLatestDryingSegment() {
        var rows = linear(48, 66, -.5);
        // Earlier dry-down was 10 points lower; watering lifts it at -24h.
        for (int i = 0; i < 24; i++) {
            var r = rows.get(i);
            rows.set(i, new MoistureTrendAnalyzer.Reading(r.at(), r.value() - 10));
        }
        var r = run(rows);
        assertThat(r.segmentStart()).isEqualTo(NOW.minusSeconds(24 * 3600));
        assertThat(r.pointsUsed()).isEqualTo(25);
        assertThat(r.slopePerHour()).isEqualTo(-.5);
        assertThat(r.hoursToLower()).isEqualTo(12);
        assertThat(r.dataQuality().events()).isPositive();
    }

    @Test
    void noisyDryingReportsFitQuality() {
        var rows = linear(48, 66, -.5);
        Random random = new Random(71);
        for (int i = 0; i < rows.size(); i++) {
            var r = rows.get(i);
            rows.set(i, new MoistureTrendAnalyzer.Reading(r.at(), r.value() + random.nextGaussian() * .3));
        }
        var r = run(rows);
        assertThat(r.state()).isEqualTo(State.DRYING);
        assertThat(r.slopePerHour()).isCloseTo(-.5, within(.02));
        assertThat(r.r2()).isBetween(.9, 1.0);
    }

    @Test
    void stuckSensorSuppressesAllFitAndProjectionNumbers() {
        noProjection(run(linear(48, 100, 0)));
    }

    @Test
    void isolatedSpikeIsExcludedWithoutDiscardingReturnToNormal() {
        var rows = linear(48, 66, -.5);
        rows.set(30, new MoistureTrendAnalyzer.Reading(rows.get(30).at(), 100.0));
        var r = run(rows);
        assertThat(r.dataQuality().spikes()).isEqualTo(1);
        assertThat(r.pointsUsed()).isEqualTo(48);
        assertThat(r.slopePerHour()).isCloseTo(-.5, within(1e-10));
        assertThat(r.confidence()).isEqualTo(Confidence.MEDIUM);
    }

    @Test
    void sparseDataHasNoProjectionNumbers() {
        noProjection(run(List.of(new MoistureTrendAnalyzer.Reading(NOW.minusSeconds(3600), 70.0),
                new MoistureTrendAnalyzer.Reading(NOW, 69.0))));
    }

    @Test
    void alreadyBelowHasNoFutureCrossing() {
        var r = run(linear(48, 59, -.5));
        assertThat(r.state()).isEqualTo(State.ALREADY_BELOW);
        assertThat(r.hoursToLower()).isNull();
        assertThat(r.projectedAt()).isNull();
    }

    @Test
    void risingAndFlatAreNotDrying() {
        assertThat(run(linear(48, 80, .1)).state()).isEqualTo(State.NOT_DRYING);
        config.setStuckConsecutive(60);
        var flat = run(linear(48, 75, 0));
        assertThat(flat.state()).isEqualTo(State.NOT_DRYING);
        assertThat(flat.hoursToLower()).isNull();
    }

    @Test
    void stageDependentTargetsComeFromThresholdPolicy() {
        var policy = new ThresholdPolicy();
        var rows = linear(48, 75, -.25);
        var flower = policy.getSoilMoistureRange(GrowthStage.RA_HOA);
        var fruit = policy.getSoilMoistureRange(GrowthStage.PHAT_TRIEN_TRAI);
        var a = analyzer.analyze(rows, flower.min(), flower.max(), GrowthStage.RA_HOA, null);
        var b = analyzer.analyze(rows, fruit.min(), fruit.max(), GrowthStage.PHAT_TRIEN_TRAI, null);
        assertThat(a.targetMin()).isEqualTo(70);
        assertThat(b.targetMin()).isEqualTo(60);
        assertThat(a.hoursToLower()).isEqualTo(20);
        assertThat(b.hoursToLower()).isEqualTo(60);
    }

    @Test
    void staleAndLatestInvalidReadingsNeverProduceForecast() {
        var rows = linear(48, 66, -.5);
        noProjection(run(rows.subList(0, 40)));
        rows.set(48, new MoistureTrendAnalyzer.Reading(NOW, 101.0));
        var r = run(rows);
        noProjection(r);
        assertThat(r.dataQuality().outOfRangeValues()).isEqualTo(1);
    }

    @Test
    void poorR2SuppressesForecast() {
        var rows = linear(48, 75, 0);
        for (int i = 0; i < rows.size(); i++) {
            rows.set(i, new MoistureTrendAnalyzer.Reading(rows.get(i).at(), 75.0 + (i % 2 == 0 ? 1 : -1)));
        }
        noProjection(run(rows));
    }

    @Test
    void conflictingDuplicatesCannotDependOnInputOrder() {
        var rows = linear(48, 66, -.5);
        rows.add(new MoistureTrendAnalyzer.Reading(NOW, 90.0));
        noProjection(run(rows));
        Collections.reverse(rows);
        noProjection(run(rows));
    }

    @Test
    void futureDataNeverChangesHistoricalAnalysis() {
        var rows = linear(48, 66, -.5);
        var before = run(rows);
        rows.add(new MoistureTrendAnalyzer.Reading(NOW.plusSeconds(1), 100.0));
        assertThat(run(rows)).isEqualTo(before);
    }

    @Test
    void minimumCoverageAndGapAreConfigurable() {
        config.setMinCoverage(.99);
        var rows = linear(48, 66, -.5);
        rows.remove(10);
        noProjection(run(rows));
        config.setMinCoverage(.25);
        config.setMaxGapMinutes(90);
        noProjection(run(rows));
    }

    @Test
    void lowConfidenceIsExplicitWhenMinimumOnlyPasses() {
        var rows = linear(48, 66, -.5).stream().filter(r -> Duration.between(r.at(), NOW).toHours() % 3 == 0).toList();
        var r = run(rows);
        assertThat(r.state()).isEqualTo(State.DRYING);
        assertThat(r.confidence()).isEqualTo(Confidence.LOW);
    }

    @Test
    void invalidWindowIsRejected() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> analyzer.analyze(List.of(), 60.0, 80.0, GrowthStage.RA_HOA, 0));
    }

    @Test
    void slowRiseOutsideTwoHourWindowIsNotWateringEvent() {
        var r = run(linear(48, 85, .2));
        assertThat(r.dataQuality().events()).isZero();
        assertThat(r.state()).isEqualTo(State.NOT_DRYING);
    }

    @Test
    void olderOutOfRangePointIsCountedAndExcluded() {
        var rows = linear(48, 66, -.5);
        rows.set(20, new MoistureTrendAnalyzer.Reading(rows.get(20).at(), -1.0));
        var r = run(rows);
        assertThat(r.dataQuality().outOfRangeValues()).isEqualTo(1);
        assertThat(r.pointsUsed()).isEqualTo(48);
        assertThat(r.slopePerHour()).isCloseTo(-.5, within(1e-10));
        assertThat(r.confidence()).isEqualTo(Confidence.LOW);
    }
}
