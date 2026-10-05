package ctu.project.DuriCare.agent.knowledge;

import ctu.project.DuriCare.agent.knowledge.KnowledgeEntry.Tier;

public record KnowledgeHit(String id, String content, String sourceName, Tier tier, String sourceUrl,
        double similarity, double tierWeight, double finalScore) {}
