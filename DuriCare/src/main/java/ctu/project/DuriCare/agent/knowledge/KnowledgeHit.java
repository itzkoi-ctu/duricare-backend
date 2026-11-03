package ctu.project.DuriCare.agent.knowledge;

import ctu.project.DuriCare.agent.knowledge.KnowledgeEntry.Tier;

public record KnowledgeHit(String id, String content, String sourceName, Tier tier, String sourceUrl,
                           double similarity, double tierWeight, double finalScore,
                           @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
                           KnowledgeProvenance provenance) {
    public KnowledgeHit(String id, String content, String sourceName, Tier tier, String sourceUrl,
                        double similarity, double tierWeight, double finalScore) {
        this(id, content, sourceName, tier, sourceUrl, similarity, tierWeight, finalScore, null);
    }
}
