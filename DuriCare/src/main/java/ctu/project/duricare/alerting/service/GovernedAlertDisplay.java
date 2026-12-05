package ctu.project.duricare.alerting.service;

import java.util.Objects;

import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;

/** HUMAN-approved abbreviated scheduler display; full identities stay in knowledge_evidence. */
public final class GovernedAlertDisplay {
    private static final int OUTPUT_LIMIT = 1000, FOOTER_LIMIT = 300, TITLE_LIMIT = 80;
    private GovernedAlertDisplay() {
    }

    public record Output(String message, String notification) {
    }

    public static Output render(String modelUsed, String computed, String explanation, String zoneCode,
            GovernedEvidence evidence) {
        if (evidence.rejected()) {
            throw new GovernedEvidence.Rejected();
        }
        String zone = "[" + zoneCode + "] ";
        String prefix = "[modelUsed=" + modelUsed + "] " + computed;
        // Both stored message and notification fit, including the existing zone header.
        int available = Math.min(OUTPUT_LIMIT, OUTPUT_LIMIT - zone.length()) - prefix.length();
        if (available < 1) {
            throw new IllegalStateException("Scheduler metadata exceeds output budget");
        }
        String footer = footer(evidence, Math.min(FOOTER_LIMIT, available - 1));
        String message = prefix + shorten(explanation, available - footer.length()) + footer;
        return new Output(message, zone + message);
    }

    private static String footer(GovernedEvidence evidence, int limit) {
        var hits = evidence.selected();
        if (hits.isEmpty()) {
            return "";
        }
        StringBuilder text = new StringBuilder("\nNguồn đã duyệt (" + hits.size() + " đoạn): ");
        int shown = 0;
        for (var hit : hits) {
            String suffix = " (r" + hit.provenance().revisionNumber() + ", tầng " + hit.tier().name() + ")";
            String separator = shown == 0 ? "" : "; ";
            int titleBudget = Math.min(TITLE_LIMIT, limit - text.length() - separator.length() - suffix.length()
                    - omitted(hits.size() - shown - 1).length());
            if (titleBudget < 1) {
                break;
            }
            text.append(separator).append(shorten(Objects.requireNonNull(hit.sourceName()), titleBudget))
                    .append(suffix);
            shown++;
        }
        if (shown == 0) {
            throw new IllegalStateException("Scheduler metadata leaves no citation display budget");
        }
        text.append(omitted(hits.size() - shown));
        if (text.length() > limit) {
            throw new IllegalStateException("Scheduler citation display exceeds budget");
        }
        return text.toString();
    }

    private static String omitted(int count) {
        return count == 0 ? "" : "; +" + count + " đoạn rút gọn";
    }

    private static String shorten(String value, int units) {
        if (value.length() <= units) {
            return value;
        }
        if (units < 1) {
            return "";
        }
        int end = units - 1;
        if (end > 0 && Character.isHighSurrogate(value.charAt(end - 1))) {
            end--;
        }
        return value.substring(0, end) + "…";
    }
}
