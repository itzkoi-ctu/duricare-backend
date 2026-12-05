package ctu.project.duricare.knowledge.retrieval;

import java.text.Normalizer;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import ctu.project.duricare.knowledge.retrieval.dto.CitationEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeHit;

import static org.assertj.core.api.Assertions.assertThat;

/** Explicit source/tier attribution tests; these do not assess claim entailment. */
class CitationAttributionTest {
    private KnowledgeHit hit(String source, KnowledgeEntry.Tier tier) {
        return new KnowledgeHit("TEST", "TEST content", source, tier, null, 1, 1, 1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"A", "B", "C", "D", "E", "UNKNOWN"})
    void retainsExactlyReturnedTier(String tier) {
        var evidence = new CitationEvidence();
        evidence.record(List.of(hit("TEST nguồn", KnowledgeEntry.Tier.valueOf(tier))));
        assertThat(evidence.hasUnsupportedCitations("Căn cứ: TEST nguồn (tầng " + tier + ")")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Căn cứ: TEST nguồn", "Căn cứ: TEST nguồn (tầng A", "Căn cứ:", "Căn cứ: TEST nguồn (tầng )",
            "Căn cứ: TEST nguồn (tầng A) Căn cứ: TEST nguồn (tầng A)", "Căn cứ: TEST nguồn\n(tầng A)"})
    void malformedExplicitAttributionCannotBypassGuard(String draft) {
        var evidence = new CitationEvidence();
        evidence.record(List.of(hit("TEST nguồn", KnowledgeEntry.Tier.A)));
        assertThat(evidence.hasUnsupportedCitations(draft)).isTrue();
    }

    @Test
    void unicodeNormalizationAndParenthesesInTitleRetainSupportedAttribution() {
        var evidence = new CitationEvidence();
        evidence.record(List.of(hit("TEST hướng dẫn (bản 2)", KnowledgeEntry.Tier.B)));
        String draft = "**Căn cứ:** **TEST hướng dẫn (bản 2)** (tầng **B**)";
        assertThat(evidence.hasUnsupportedCitations(Normalizer.normalize(draft, Normalizer.Form.NFD))).isFalse();
    }

    @Test
    void missingSourceAndMissingTierAreNeverPromoted() {
        var evidence = new CitationEvidence();
        evidence.record(List.of(hit("  ", KnowledgeEntry.Tier.A), hit("TEST unclassified", null)));
        assertThat(evidence.hasUnsupportedCitations("Căn cứ: chưa xác định nguồn (tầng UNKNOWN)")).isFalse();
        assertThat(evidence.hasUnsupportedCitations("Căn cứ: chưa xác định nguồn (tầng A)")).isTrue();
        assertThat(evidence.hasUnsupportedCitations("Căn cứ: TEST unclassified (tầng UNKNOWN)")).isFalse();
        assertThat(evidence.hasUnsupportedCitations("Căn cứ: TEST unclassified (tầng A)")).isTrue();
    }

    @Test
    void ordinaryDataAnswersWithoutCitationMarkerRemainCompatible() {
        var evidence = new CitationEvidence();
        assertThat(evidence.hasUnsupportedCitations(null)).isFalse();
        assertThat(evidence.hasUnsupportedCitations("Nhiệt độ: 0°C; chưa có độ ẩm đất.")).isFalse();
    }

    @Test
    void independentInvocationsCannotBorrowPreviouslyRetrievedSources() {
        var first = new CitationEvidence();
        first.record(List.of(hit("TEST source", KnowledgeEntry.Tier.A)));
        var second = new CitationEvidence();
        assertThat(first.hasUnsupportedCitations("Căn cứ: TEST source (tầng A)")).isFalse();
        assertThat(second.hasUnsupportedCitations("Căn cứ: TEST source (tầng A)")).isTrue();
    }

    @Test
    void parallelCallbackEvidenceDoesNotCrossCombineSourceTierPairs() {
        var evidence = new CitationEvidence();
        IntStream.range(0, 100).parallel().forEach(i -> evidence
                .record(List.of(hit("TEST source " + i, i % 2 == 0 ? KnowledgeEntry.Tier.A : KnowledgeEntry.Tier.B))));
        for (int i = 0; i < 100; i++) {
            assertThat(evidence
                    .hasUnsupportedCitations("Căn cứ: TEST source " + i + " (tầng " + (i % 2 == 0 ? "A" : "B") + ")"))
                    .isFalse();
            assertThat(evidence
                    .hasUnsupportedCitations("Căn cứ: TEST source " + i + " (tầng " + (i % 2 == 0 ? "B" : "A") + ")"))
                    .isTrue();
        }
    }
}
