package ctu.project.duricare.evaluation;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class EvaluationMetricsTest {
    @Test
    void perfectOrderingHasUnitScores() {
        var s = EvaluationMetrics.score(List.of("a", "b"), Map.of("a", 3, "b", 1), 2);
        assertThat(s.recall()).isEqualTo(1);
        assertThat(s.reciprocalRank()).isEqualTo(1);
        assertThat(s.ndcg()).isEqualTo(1);
    }
    @Test
    void handCalculatedRecallAndReciprocalRank() {
        var s = EvaluationMetrics.score(List.of("x", "b", "a"), Map.of("a", 3, "b", 1), 2);
        assertThat(s.recall()).isEqualTo(.5);
        assertThat(s.reciprocalRank()).isEqualTo(.5);
        assertThat(s.ndcg()).isCloseTo((1 / (Math.log(3) / Math.log(2))) / (7 + 1 / (Math.log(3) / Math.log(2))),
                within(1e-12));
    }
    @Test
    void gradedGainUsesExponentialConvention() {
        var s = EvaluationMetrics.score(List.of("b", "a"), Map.of("a", 3, "b", 1), 2);
        assertThat(s.ndcg()).isCloseTo((1 + 7 / (Math.log(3) / Math.log(2))) / (7 + 1 / (Math.log(3) / Math.log(2))),
                within(1e-12));
    }
    @Test
    void dedupOccursBeforeTopKAndDoesNotInflateRecall() {
        var s = EvaluationMetrics.score(List.of("a", "a", "b"), Map.of("a", 1, "b", 1), 2);
        assertThat(s.recall()).isEqualTo(1);
        assertThat(s.returnedDistinct()).isEqualTo(2);
    }
    @Test
    void noRelevantItemsIsUndefinedNotPerfect() {
        var s = EvaluationMetrics.score(List.of("x"), Map.of("a", 0), 3);
        assertThat(s.status()).isEqualTo("NO_RELEVANT_ITEMS");
        assertThat(s.recall()).isNull();
        assertThat(s.reciprocalRank()).isNull();
        assertThat(s.ndcg()).isNull();
    }
    @Test
    void unlabeledNeverBecomesNumericZero() {
        var s = EvaluationMetrics.score(List.of("x"), null, 3);
        assertThat(s.status()).isEqualTo("UNLABELED");
        assertThat(s.recall()).isNull();
        assertThat(s.ndcg()).isNull();
    }
    @Test
    void emptyRankingWithRelevantGoldScoresZero() {
        var s = EvaluationMetrics.score(List.of(), Map.of("a", 1), 3);
        assertThat(s.recall()).isZero();
        assertThat(s.reciprocalRank()).isZero();
        assertThat(s.ndcg()).isZero();
    }
    @Test
    void absentRetrievedJudgmentsCountNonrelevantUnderClosedQrelsPolicy() {
        assertThat(EvaluationMetrics.score(List.of("x"), Map.of("a", 1), 1).recall()).isZero();
    }
    @Test
    void kCannotBeZeroNegativeOrUnbounded() {
        for (int k : new int[]{0, -1, 65}) {
            assertThatThrownBy(() -> EvaluationMetrics.score(List.of(), Map.of(), k))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
    @Test
    void invalidGradesAndRankIdentitiesAreRefused() {
        assertThatThrownBy(() -> EvaluationMetrics.score(List.of("a"), Map.of("a", 4), 3))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> EvaluationMetrics.score(List.of(""), Map.of(), 3))
                .isInstanceOf(IllegalArgumentException.class);
    }
    @Test
    void allRelevanceOutsideKRemainsInRecallDenominator() {
        var s = EvaluationMetrics.score(List.of("a"), Map.of("a", 1, "b", 1, "c", 1), 1);
        assertThat(s.recall()).isCloseTo(1. / 3, within(1e-12));
        assertThat(s.ndcg()).isEqualTo(1);
    }
    @Test
    void mrrIsMeanOfPerQuestionReciprocalRanks() {
        var mean = EvaluationMetrics.mean(List.of(EvaluationMetrics.score(List.of("a"), Map.of("a", 1), 3),
                EvaluationMetrics.score(List.of("x", "a"), Map.of("a", 1), 3)));
        assertThat(mean.mrr()).isEqualTo(.75);
        assertThat(mean.meanRecall()).isEqualTo(1);
        assertThat(mean.labeledQuestions()).isEqualTo(2);
    }
    @Test
    void macroMeanReportsExcludedUnlabeledAndUndefinedQuestions() {
        var mean = EvaluationMetrics.mean(List.of(EvaluationMetrics.score(List.of("a"), Map.of("a", 1), 3),
                EvaluationMetrics.score(List.of(), null, 3), EvaluationMetrics.score(List.of(), Map.of(), 3)));
        assertThat(mean.mrr()).isEqualTo(1);
        assertThat(mean.unlabeledQuestions()).isEqualTo(1);
        assertThat(mean.noRelevantQuestions()).isEqualTo(1);
    }
    @Test
    void allUnlabeledDoesNotAcquireArtificialMeanZero() {
        var mean = EvaluationMetrics.mean(List.of(EvaluationMetrics.score(List.of(), null, 3)));
        assertThat(mean.status()).isEqualTo("NOT_ASSESSED");
        assertThat(mean.mrr()).isNull();
    }
    @Test
    void aggregateRejectsMixedFrozenK() {
        assertThatThrownBy(() -> EvaluationMetrics.mean(
                List.of(EvaluationMetrics.score(List.of(), null, 1), EvaluationMetrics.score(List.of(), null, 3))))
                .hasMessageContaining("MIXED_K");
    }
}
