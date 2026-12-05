package ctu.project.duricare.telemetry.analytics;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.telemetry.analytics.service.MoistureBacktest;
import ctu.project.duricare.telemetry.analytics.service.MoistureTrendAnalyzer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class MoistureBacktestTest {
    final Instant now = MoistureTrendAnalyzerTest.NOW;
    final MoistureTrendAnalyzer analyzer = new MoistureTrendAnalyzer(MoistureTrendAnalyzerTest.hourlyProperties(),
            Clock.fixed(now, ZoneOffset.UTC));

    @Test
    void linearBacktestHasZeroMaeAndNoFutureLeakage() {
        var result = MoistureBacktest.run(new MoistureBacktest.Request("TEST", now.minusSeconds(24 * 3600), now, 6.0),
                MoistureTrendAnalyzerTest.linear(72, 57, -.5), 60.0, 80.0, GrowthStage.PHAT_TRIEN_TRAI, analyzer, now);
        assertThat(result.maeHours()).isEqualTo(0);
        assertThat(result.predictions()).isEqualTo(3);
        assertThat(result.coverage()).isEqualTo(.6);
        assertThat(result.evaluatedPredictions()).isEqualTo(3);
        assertThat(result.results().get(0).projectedAt()).isEqualTo(now.minusSeconds(6 * 3600));
    }

    @Test
    void unreachedCrossingsAreCensoredNotZeroError() {
        var r = MoistureBacktest.run(new MoistureBacktest.Request("TEST", now.minusSeconds(12 * 3600), now, 6.0),
                MoistureTrendAnalyzerTest.linear(60, 66, -.5), 60.0, 80.0, GrowthStage.PHAT_TRIEN_TRAI, analyzer, now);
        assertThat(r.predictions()).isEqualTo(3);
        assertThat(r.censoredPredictions()).isEqualTo(3);
        assertThat(r.maeHours()).isNull();
        assertThat(r.evaluationCoverage()).isZero();
    }

    @Test
    void invalidAndUnboundedBacktestsAreRejected() {
        assertThatIllegalArgumentException().isThrownBy(() -> MoistureBacktest
                .validate(new MoistureBacktest.Request("TEST", now.minusSeconds(3600), now, 0.0), now));
        assertThatIllegalArgumentException().isThrownBy(() -> MoistureBacktest
                .validate(new MoistureBacktest.Request("TEST", now.minus(Duration.ofDays(91)), now, 1.0), now));
        assertThatIllegalArgumentException().isThrownBy(() -> MoistureBacktest
                .validate(new MoistureBacktest.Request("TEST", now.minusSeconds(3600), now.plusSeconds(1), 1.0), now));
    }

    @Test
    void futureSpikeCannotBecomeObservedGroundTruthCrossing() {
        var data = MoistureTrendAnalyzerTest.linear(60, 66, -.5);
        data.set(data.size() - 1, new MoistureTrendAnalyzer.Reading(now, 0.0));
        var r = MoistureBacktest.run(new MoistureBacktest.Request("TEST", now.minusSeconds(12 * 3600), now, 6.0), data,
                60.0, 80.0, GrowthStage.PHAT_TRIEN_TRAI, analyzer, now);
        assertThat(r.evaluatedPredictions()).isZero();
        assertThat(r.maeHours()).isNull();
        assertThat(r.censoredPredictions()).isEqualTo(r.predictions());
    }
}
