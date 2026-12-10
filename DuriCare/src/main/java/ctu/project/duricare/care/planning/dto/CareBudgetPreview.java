package ctu.project.duricare.care.planning.dto;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Live read projection only; it is never stored in a draft, job, receipt or cycle. */
public record CareBudgetPreview(
        String schemaVersion, Instant computedAt, String status, String reason, String operation, String ceilingBasis,
        Scope scope, Candidate candidate, Profile profile, Cycle cycle, Rule rule, Window window,
        Replacement replacement, Totals totals) {
    public static final String VERSION = "CCP-BUDGET-PREVIEW-1";

    public record Scope(String actorId, String farmId, String zoneId) {
    }

    public record Candidate(String kind, String id, String version, String contextHash, String resultHash,
            String draftHash) {
    }

    public record Profile(String revisionId, String hash, String treeCount) {
    }

    public record Cycle(String id, String version, String historyEpoch, String reconciledEpoch) {
    }

    public record Rule(String revisionId, String version, String artifactHash, String schemaVersion) {
    }

    public record Window(String start, String end) {
    }

    public record Replacement(String planId, String version, String draftHash) {
    }

    public record Amounts(@JsonProperty("N") String n, @JsonProperty("P2O5") String p2o5,
            @JsonProperty("K2O") String k2o) {
    }

    public record Totals(Amounts completedTotal, Amounts reservedTotalBeforeRelease, Amounts releasedByReplacedPlan,
            Amounts reservedTotalAfterRelease, Amounts candidateTotal, Amounts projectedTotal, Amounts ceilingTotal,
            Amounts boundCycleCeilingTotal) {
    }
}
