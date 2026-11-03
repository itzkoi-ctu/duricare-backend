package ctu.project.DuriCare.agent.knowledge;

import ctu.project.DuriCare.device.enums.GrowthStage;

public record KnowledgeEntry(String id, Topic topic, GrowthStage stage, String content, Source source) {
    public enum Topic {IRRIGATION, FERTILIZATION, GENERAL}

    public enum Tier {A, B, C, D, E, UNKNOWN}

    public record Source(String name, Tier tier, String url, Integer year) {
    }

    public Tier tier() {
        return source == null ? Tier.UNKNOWN : source.tier();
    }
}
