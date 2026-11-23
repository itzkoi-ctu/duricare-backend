package ctu.project.DuriCare.agent.knowledge;

import ctu.project.DuriCare.agent.knowledge.KnowledgeEntry.Tier;

public record KnowledgeHit(String id, String content, String sourceName, Tier tier, String sourceUrl,
                           double similarity, double tierWeight, double finalScore,
                           @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
                           KnowledgeProvenance provenance,
                           @com.fasterxml.jackson.annotation.JsonIgnore KnowledgeCitationSnapshot citationSnapshot) {
    @Override
    public String toString() {
        return "KnowledgeHit[id=" + id + ", content=" + content + ", sourceName=" + sourceName + ", tier=" + tier
                + ", sourceUrl=" + sourceUrl + ", similarity=" + similarity + ", tierWeight=" + tierWeight
                + ", finalScore=" + finalScore + ", provenance=" + provenance + "]";
    }
    public KnowledgeHit(String id, String content, String sourceName, Tier tier, String sourceUrl,
                        double similarity, double tierWeight, double finalScore, KnowledgeProvenance provenance) {
        this(id, content, sourceName, tier, sourceUrl, similarity, tierWeight, finalScore, provenance, null);
    }
    public KnowledgeHit(String id, String content, String sourceName, Tier tier, String sourceUrl,
                        double similarity, double tierWeight, double finalScore) {
        this(id, content, sourceName, tier, sourceUrl, similarity, tierWeight, finalScore, null, null);
    }
}
