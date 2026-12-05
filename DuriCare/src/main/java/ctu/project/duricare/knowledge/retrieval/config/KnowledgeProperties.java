package ctu.project.duricare.knowledge.retrieval.config;

import java.util.EnumMap;
import java.util.Map;

import jakarta.annotation.PostConstruct;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry.Tier;

@Component
@ConfigurationProperties(prefix = "knowledge")
@Data
public class KnowledgeProperties {
    private Rank rank = new Rank();
    private double minFinalScore = 0;

    public enum Mode {
        WEIGHTED, SIMILARITY_ONLY
    }

    @Data
    public static class Rank {
        private Mode mode = Mode.WEIGHTED;
        private int candidates = 8;
        // 'return' is a Java keyword; bind via conventional property accessors.
        private int returnCount = 3;

        public int getReturn() {
            return returnCount;
        }

        public void setReturn(int value) {
            returnCount = value;
        }

        private double similarityWeight = .7;
        private double tierWeight = .3;
        private Map<Tier, Double> tierWeights = new EnumMap<>(
                Map.of(Tier.A, 1., Tier.B, .9, Tier.C, .85, Tier.D, .5, Tier.E, .6, Tier.UNKNOWN, .5));
    }

    @PostConstruct
    public void validate() {
        if (rank == null || rank.mode == null || rank.candidates < 1 || rank.returnCount < 1
                || rank.returnCount > rank.candidates || !valid(rank.similarityWeight) || !valid(rank.tierWeight)
                || Math.abs(rank.similarityWeight + rank.tierWeight - 1) > 1e-9 || !valid(minFinalScore)
                || rank.tierWeights == null) {
            throw new IllegalStateException(
                    "Invalid knowledge ranking configuration: weights must sum to 1 and 1 <= return <= candidates");
        }
        for (Tier tier : Tier.values()) {
            Double weight = rank.tierWeights.get(tier);
            if (weight == null || !valid(weight)) {
                throw new IllegalStateException("Invalid/missing tier weight: " + tier);
            }
        }
    }

    private static boolean valid(double value) {
        return Double.isFinite(value) && value >= 0 && value <= 1;
    }
}
