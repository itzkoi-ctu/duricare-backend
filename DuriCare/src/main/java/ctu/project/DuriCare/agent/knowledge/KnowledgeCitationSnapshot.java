package ctu.project.DuriCare.agent.knowledge;

/** Public attribution captured from authoritative PG, never from model output. */
public record KnowledgeCitationSnapshot(KnowledgeProvenance reference, String sourceTitle, String tier,
                                        Integer year, String sourceUrl, String originClass, String authorState,
                                        String publicAuthorName, String originStatus, String originHash) {
    public KnowledgeCitationSnapshot {
        if (reference == null || sourceTitle == null || sourceTitle.isBlank() || sourceTitle.length() > 300
                || tier == null || !java.util.Set.of("A","B","C","D","E","UNKNOWN").contains(tier)
                || !java.util.Set.of("EXPERT_AUTHORED","EXTERNAL_REFERENCE","UNDETERMINED").contains(originClass)
                || !java.util.Set.of("NAMED","UNKNOWN","WITHHELD").contains(authorState)
                || !java.util.Set.of("REVIEWED","LEGACY_UNDETERMINED").contains(originStatus)
                || publicAuthorName != null && (publicAuthorName.isBlank() || publicAuthorName.length() > 300
                    || publicAuthorName.codePoints().anyMatch(Character::isISOControl))
                || authorState.equals("NAMED") != (publicAuthorName != null))
            throw new IllegalArgumentException("Invalid public citation snapshot");
        if (sourceUrl != null) {
            var uri = java.net.URI.create(sourceUrl);
            if (sourceUrl.length() > 2048 || uri.getUserInfo() != null || uri.getHost() == null
                    || !("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme())))
                throw new IllegalArgumentException("Invalid citation URL");
        }
        if (originStatus.equals("LEGACY_UNDETERMINED") && (!originClass.equals("UNDETERMINED")
                || !authorState.equals("UNKNOWN") || originHash != null))
            throw new IllegalArgumentException("Invalid legacy origin");
        if (originStatus.equals("REVIEWED")) {
            var value = new java.util.LinkedHashMap<String,Object>();
            value.put("originClass",originClass); value.put("authorState",authorState); value.put("publicAuthorName",publicAuthorName);
            String computed = ctu.project.DuriCare.knowledge.importing.ImportPolicy.sha(
                    ctu.project.DuriCare.knowledge.importing.ImportJson.encode(value));
            if (originClass.equals("UNDETERMINED") || !computed.equals(originHash))
                throw new IllegalArgumentException("Invalid reviewed origin hash");
        }
    }
}
