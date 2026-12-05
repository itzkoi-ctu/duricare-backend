package ctu.project.duricare.alerting;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import ctu.project.duricare.alerting.service.GovernedAlertDisplay;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeHit;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeProvenance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GovernedAlertDisplayTest {
    GovernedEvidence evidence(int count, boolean longMetadata) {
        var e = new GovernedEvidence();
        for (int i = 0; i < count; i++) {
            var p = new KnowledgeProvenance("GOVERNED", new UUID(0, i + 1), new UUID(1, i + 1), new UUID(2, i + 1),
                    new UUID(3, i + 1), i + 1, new UUID(4, i + 1),
                    longMetadata ? "TEST locator " + "x".repeat(480) : "TEST section", "a".repeat(64), "b".repeat(64),
                    "DURI-1B-v1");
            e.accept(List.of(new KnowledgeHit(p.hitId(), "TEST content",
                    longMetadata ? "TEST😀".repeat(50) : "TEST source", KnowledgeEntry.Tier.A,
                    longMetadata ? "https://example.invalid/" + "x".repeat(1800) : null, .9, 1, .93, p)));
        }
        return e;
    }
    void unicode(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isHighSurrogate(c)) {
                assertThat(i + 1).isLessThan(text.length());
                assertThat(Character.isLowSurrogate(text.charAt(++i))).isTrue();
            } else {
                assertThat(Character.isLowSurrogate(c)).isFalse();
            }
        }
    }
    @Test
    void singleSourceKeepsValid880CharacterAssessmentWithoutCitationInducedRejection() {
        String explanation = "TEST-valid ".repeat(80);
        var e = evidence(1, false);
        var out = GovernedAlertDisplay.render("TEST/model", "", explanation, "TEST-zone", e);
        assertThat(out.message()).contains(explanation, "TEST source (r1, tầng A)");
        assertThat(out.message().length()).isLessThanOrEqualTo(1000);
        assertThat(out.notification()).startsWith("[TEST-zone] ");
        assertThat(out.notification().length()).isLessThanOrEqualTo(1000);
    }
    @Test
    void longMultipleMetadataUsesExplicitAbbreviationsAndPreservesEveryReferenceAndComputedNumber() {
        var e = evidence(64, true);
        var before = e.bundle(Instant.EPOCH);
        String computed = "Dự báo có điều kiện: 0.123 điểm %/giờ; còn 2.345 giờ. ";
        var out = GovernedAlertDisplay.render("TEST/model", computed, "TEST😀".repeat(145),
                "TEST-zone-" + "z".repeat(100), e);
        assertThat(out.message()).startsWith("[modelUsed=TEST/model] " + computed)
                .contains("Nguồn đã duyệt (64 đoạn)", "…", "đoạn rút gọn", "tầng A").doesNotContain("https://");
        assertThat(out.message().substring(out.message().indexOf("\nNguồn")).length()).isLessThanOrEqualTo(300);
        assertThat(out.message().length()).isLessThanOrEqualTo(1000);
        assertThat(out.notification().length()).isLessThanOrEqualTo(1000);
        unicode(out.message());
        unicode(out.notification());
        assertThat(e.references()).hasSize(64);
        assertThat(e.bundle(Instant.EPOCH)).isEqualTo(before);
        assertThat(GovernedAlertDisplay.render("TEST/model", computed, "TEST😀".repeat(145),
                "TEST-zone-" + "z".repeat(100), e)).isEqualTo(out);
    }
    @Test
    void noGovernedReferencesDoesNotInventAttributionAndRejectedCollectorCannotRender() {
        var e = new GovernedEvidence();
        assertThat(GovernedAlertDisplay.render("TEST/model", "", "TEST explanation", "TEST-zone", e).message())
                .doesNotContain("Nguồn");
        e.discard();
        assertThatThrownBy(() -> GovernedAlertDisplay.render("TEST/model", "", "TEST explanation", "TEST-zone", e))
                .isInstanceOf(GovernedEvidence.Rejected.class);
    }
}
