package ctu.project.duricare.evaluation;

import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Offline metric definitions. Formula fixtures are never corpus-quality evidence. */
public final class EvaluationMetrics {
    private EvaluationMetrics() {
    }

    public record Scores(String status, Double recall, Double reciprocalRank, Double ndcg, int k, int relevant,
            int returnedDistinct) {
    }

    public record Mean(String status, Double meanRecall, Double mrr, Double meanNdcg, int labeledQuestions,
            int unlabeledQuestions, int noRelevantQuestions) {
    }

    /** Macro mean for one mode and one frozen K/protocol; report exclusions. */
    public static Mean mean(List<Scores> values) {
        int labeled = 0, unlabeled = 0, undefined = 0;
        double recall = 0, rr = 0, ndcg = 0;
        Integer k = null;
        for (var s : values) {
            Objects.requireNonNull(s);
            if (k == null) {
                k = s.k();
            }
            if (k != s.k()) {
                throw new IllegalArgumentException("MIXED_K_PROTOCOL");
            }
            switch (s.status()) {
                case "UNLABELED" -> unlabeled++;
                case "NO_RELEVANT_ITEMS" -> undefined++;
                case "LABELED" -> {
                    for (Double n : List.of(s.recall(), s.reciprocalRank(), s.ndcg())) {
                        if (!Double.isFinite(n) || n < 0 || n > 1 + 1e-12) {
                            throw new IllegalArgumentException("INVALID_METRIC_VALUE");
                        }
                    }
                    labeled++;
                    recall += s.recall();
                    rr += s.reciprocalRank();
                    ndcg += s.ndcg();
                }
                default -> throw new IllegalArgumentException("INVALID_METRIC_STATUS");
            }
        }
        return labeled == 0
                ? new Mean("NOT_ASSESSED", null, null, null, 0, unlabeled, undefined)
                : new Mean("LABELED_MACRO_MEAN", recall / labeled, rr / labeled, ndcg / labeled, labeled, unlabeled,
                        undefined);
    }

    public static Scores score(List<String> ranked, Map<String, Integer> grades, int k) {
        if (k < 1 || k > 64) {
            throw new IllegalArgumentException("INVALID_K");
        }
        Objects.requireNonNull(ranked);
        if (ranked.stream().anyMatch(x -> x == null || x.isBlank())) {
            throw new IllegalArgumentException("INVALID_RANK_ID");
        }
        var distinct = new LinkedHashSet<>(ranked);
        var top = distinct.stream().limit(k).toList();
        if (grades == null) {
            return new Scores("UNLABELED", null, null, null, k, 0, top.size());
        }
        if (grades.entrySet().stream().anyMatch(e -> e.getKey() == null || e.getKey().isBlank() || e.getValue() == null
                || e.getValue() < 0 || e.getValue() > 3)) {
            throw new IllegalArgumentException("INVALID_GRADE");
        }
        int relevant = (int) grades.values().stream().filter(x -> x > 0).count();
        // No relevant items is undefined retrieval quality, not a perfect result.
        if (relevant == 0) {
            return new Scores("NO_RELEVANT_ITEMS", null, null, null, k, 0, top.size());
        }
        int found = 0;
        double rr = 0, dcg = 0;
        for (int i = 0; i < top.size(); i++) {
            int grade = grades.getOrDefault(top.get(i), 0);
            if (grade > 0) {
                found++;
                if (rr == 0) {
                    rr = 1.0 / (i + 1);
                }
            }
            dcg += gain(grade) / log2(i + 2);
        }
        var ideal = grades.values().stream().sorted(Comparator.reverseOrder()).limit(k).toList();
        double idcg = 0;
        for (int i = 0; i < ideal.size(); i++) {
            idcg += gain(ideal.get(i)) / log2(i + 2);
        }
        return new Scores("LABELED", (double) found / relevant, rr, dcg / idcg, k, relevant, top.size());
    }

    private static double gain(int grade) {
        return Math.pow(2, grade) - 1;
    }
    private static double log2(int n) {
        return Math.log(n) / Math.log(2);
    }
}
