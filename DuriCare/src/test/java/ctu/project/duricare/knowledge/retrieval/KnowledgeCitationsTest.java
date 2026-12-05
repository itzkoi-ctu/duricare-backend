package ctu.project.duricare.knowledge.retrieval;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;

import ctu.project.duricare.knowledge.governance.dto.OriginDeclaration;
import ctu.project.duricare.knowledge.governance.service.KnowledgeCitationReader;
import ctu.project.duricare.knowledge.importing.service.ImportJson;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeCitationSnapshot;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeCitations;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeHit;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeProvenance;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedKnowledgeRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KnowledgeCitationsTest {
    @ParameterizedTest
    @ValueSource(strings = {"https://example.invalid/Path?Q=AbC", "HTTPS://example.invalid/Path?Q=AbC",
            "HtTpS://example.invalid/Path?Q=AbC", "HtTp://example.invalid/Path?Q=AbC"})
    void httpSchemeCasingPreservesExactSnapshotUrl(String url) {
        var ref = reference(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 1, "p1");
        var value = new KnowledgeCitationSnapshot(ref, "TEST URL", "A", 2026, url, "UNDETERMINED", "UNKNOWN", null,
                "LEGACY_UNDETERMINED", null);
        assertThat(value.sourceUrl()).isEqualTo(url);
        assertThat(KnowledgeCitations.project(List.of(value), UUID.randomUUID(), 1L).groups().get(0).sourceUrl())
                .isEqualTo(url);
    }

    @ParameterizedTest
    @ValueSource(strings = {"HTTPS://user:password@example.invalid/path", "https:/missing-host",
            "https:///missing-host", "ftp://example.invalid/path", "file:///tmp/source", "/relative"})
    void citationUrlsStillRejectCredentialsMissingHostsAndUnsupportedSchemes(String url) {
        var ref = reference(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 1, "p1");
        assertThatThrownBy(() -> new KnowledgeCitationSnapshot(ref, "TEST URL", "A", 2026, url, "UNDETERMINED",
                "UNKNOWN", null, "LEGACY_UNDETERMINED", null)).isInstanceOf(IllegalArgumentException.class);
    }
    KnowledgeProvenance reference(UUID source, UUID revision, UUID publication, UUID chunk, int number,
            String locator) {
        return new KnowledgeProvenance("GOVERNED", publication, new UUID(0, 99), source, revision, number, chunk,
                locator, "a".repeat(64), "b".repeat(64), "DURI-1B-v1");
    }
    KnowledgeCitationSnapshot snapshot(KnowledgeProvenance ref) {
        return new KnowledgeCitationSnapshot(ref, "TEST source", "A", 2026, null, "UNDETERMINED", "UNKNOWN", null,
                "LEGACY_UNDETERMINED", null);
    }
    @Test
    void groupingKeepsAllLocatorsAndSeparatesRevisionsAndPublications() {
        UUID source = UUID.randomUUID(), revision = UUID.randomUUID(), publication = UUID.randomUUID();
        var first = snapshot(reference(source, revision, publication, UUID.randomUUID(), 1, "p1"));
        var second = snapshot(reference(source, revision, publication, UUID.randomUUID(), 1, "p2"));
        var next = snapshot(
                reference(source, UUID.randomUUID(), UUID.randomUUID(), first.reference().chunkId(), 2, "p3"));
        var generation = snapshot(reference(source, revision, UUID.randomUUID(), first.reference().chunkId(), 1, "p1"));
        var result = KnowledgeCitations.project(List.of(first, second, first, next, generation), UUID.randomUUID(), 1L);
        assertThat(result.groups()).hasSize(3);
        assertThat(result.groups().get(0).chunks()).hasSize(2);
        assertThat(result.claimLinks()).isEmpty();
        assertThat(result.status()).isEqualTo("LEGACY_REFERENCE");
    }
    @Test
    void malformedOrPlainModelContentCannotCreateVerifiedMetadata() {
        var reader = new KnowledgeCitationReader(Mockito.mock(GovernedKnowledgeRepository.class));
        assertThat(reader.envelope(null, UUID.randomUUID(), 1L).groups()).isEmpty();
        assertThat(reader.envelope("Căn cứ đã xác minh: FAKE author", UUID.randomUUID(), 1L).groups()).isEmpty();
        assertThat(reader.envelope("{\"schemaVersion\":2}", UUID.randomUUID(), 1L).groups()).isEmpty();
    }
    @Test
    void reviewedNameMustMatchItsBoundHashAndIsHiddenFromProviderHitSerialization() {
        var declaration = OriginDeclaration.parse(ImportJson.JSON.readTree(
                "{\"originClass\":\"EXPERT_AUTHORED\",\"authorState\":\"NAMED\",\"publicAuthorName\":\"TEST PRIVATE DISPLAY NAME\"}"));
        var ref = reference(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 1, "p1");
        var snapshot = new KnowledgeCitationSnapshot(ref, "TEST title", "B", null, null, "EXPERT_AUTHORED", "NAMED",
                declaration.publicAuthorName(), "REVIEWED", declaration.originHash());
        var hit = new KnowledgeHit(ref.hitId(), "TEST content", "TEST title", KnowledgeEntry.Tier.B, null, .9, 0, .9,
                ref, snapshot);
        String provider = ImportJson.JSON.writeValueAsString(hit);
        assertThat(provider).doesNotContain("citationSnapshot", "TEST PRIVATE DISPLAY NAME", "EXPERT_AUTHORED",
                "originHash");
        assertThat(hit.toString()).doesNotContain("citationSnapshot", "TEST PRIVATE DISPLAY NAME", "EXPERT_AUTHORED",
                "originHash");
        assertThatThrownBy(() -> new KnowledgeCitationSnapshot(ref, "TEST title", "B", null, null, "EXPERT_AUTHORED",
                "NAMED", "FORGED", "REVIEWED", declaration.originHash())).isInstanceOf(IllegalArgumentException.class);
    }
    @Test
    void oversizedSnapshotEnvelopeRefusesAdmissionInsteadOfDroppingSources() {
        var values = new ArrayList<KnowledgeCitationSnapshot>();
        for (int i = 0; i < 64; i++) {
            var ref = reference(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 1,
                    "雨".repeat(500));
            values.add(new KnowledgeCitationSnapshot(ref, "雨".repeat(300), "A", 2026,
                    "https://example.invalid/" + "x".repeat(2000), "UNDETERMINED", "UNKNOWN", null,
                    "LEGACY_UNDETERMINED", null));
        }
        assertThatThrownBy(() -> KnowledgeCitations.project(values, UUID.randomUUID(), Long.MAX_VALUE))
                .isInstanceOf(GovernedEvidence.Rejected.class);
    }
}
