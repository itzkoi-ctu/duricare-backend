package ctu.project.duricare.knowledge.retrieval;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeHit;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeProvenance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GovernedEvidenceTest {
    static KnowledgeHit hit(UUID chunk) {
        var p = new KnowledgeProvenance("GOVERNED", UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), 1, chunk, "section1", "a".repeat(64), "b".repeat(64), "DURI-1B-v1");
        return new KnowledgeHit(p.hitId(), "TEST private-content-must-not-be-in-bundle", "TEST source",
                KnowledgeEntry.Tier.A, null, .9, 1, .93, p);
    }

    @Test
    void legacyWireShapeRemainsExactAndPublicProvenanceIsOptional() {
        var json = JsonMapper.builder().build();
        var legacy = new KnowledgeHit("old", "text", "source", KnowledgeEntry.Tier.A, null, .8, 1, .86);
        assertThat(json.readTree(json.writeValueAsString(legacy)).propertyNames()).containsExactly("id", "content",
                "sourceName", "tier", "sourceUrl", "similarity", "tierWeight", "finalScore");
        var governed = hit(UUID.randomUUID());
        assertThat(json.readTree(json.writeValueAsString(governed)).has("provenance")).isTrue();
    }

    @Test
    void bundleOnlyContainsTypedAcceptedReferencesAndNoTextOrPrompt() {
        var c = new GovernedEvidence();
        var h = hit(UUID.randomUUID());
        c.accept(List.of(h, h));
        var json = JsonMapper.builder().build();
        String encoded = json.writeValueAsString(c.bundle(Instant.parse("2026-11-02T00:00:00Z")));
        assertThat(c.references()).containsExactly(h.provenance());
        assertThat(encoded).doesNotContain("private-content", "sourceName", "prompt", "token", "acquisition");
        assertThat(json.readTree(encoded).path("gateVersion").asText()).isEqualTo("DURI-GOV-GATE-1");
    }

    @Test
    void exceeding64ReferencesRejectsWholeCollectorWithoutPartialCertification() {
        var c = new GovernedEvidence();
        for (int i = 0; i < 64; i++) {
            c.accept(List.of(hit(UUID.randomUUID())));
        }
        assertThatThrownBy(() -> c.accept(List.of(hit(UUID.randomUUID()))))
                .isInstanceOf(GovernedEvidence.Rejected.class);
        assertThat(c.rejected()).isTrue();
        assertThatThrownBy(() -> c.bundle(Instant.now())).isInstanceOf(GovernedEvidence.Rejected.class);
    }

    @Test
    void missingIdentityAndMalformedHashesCannotBecomeTypedReferences() {
        assertThatThrownBy(() -> new KnowledgeProvenance("GOVERNED", null, UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), 1, UUID.randomUUID(), "loc", "x", "y", "policy"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
