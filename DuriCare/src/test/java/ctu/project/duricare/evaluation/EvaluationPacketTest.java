package ctu.project.duricare.evaluation;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import static ctu.project.duricare.evaluation.EvaluationPacket.JSON;
import static ctu.project.duricare.evaluation.EvaluationPacket.Packet;
import static ctu.project.duricare.evaluation.EvaluationPacket.read;
import static ctu.project.duricare.evaluation.EvaluationPacket.text;
import static ctu.project.duricare.evaluation.EvaluationPacket.validate;
import static ctu.project.duricare.evaluation.EvaluationPacket.vector;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EvaluationPacketTest {
    @TempDir
    Path temp;
    static final Path INPUT = Path.of("docs/rag-eval-001/fixtures/synthetic-v1");
    Packet packet() throws Exception {
        return read(INPUT);
    }
    ObjectNode chunk(Packet p) {
        return (ObjectNode) p.corpus().get("chunks").get(0);
    }
    ObjectNode question(Packet p) {
        return (ObjectNode) p.questions().get("items").get(0);
    }
    @Test
    void frozenSyntheticSchemaHasAllIdentityAndDisclosureFields() throws Exception {
        var p = packet();
        assertThat(p.hashes()).hasSize(5);
        assertThat(p.corpus().get("chunks").size()).isEqualTo(30);
        assertThat(p.questions().get("items").size()).isEqualTo(12);
    }
    @ParameterizedTest
    @ValueSource(strings = {"id", "sourceId", "revisionId", "chunkId", "locator", "contentHash", "license",
            "disclosure", "topic", "stage", "tier", "vectorHash", "modelFingerprint"})
    void missingRequiredChunkFieldIsRefused(String field) throws Exception {
        var p = packet();
        chunk(p).remove(field);
        assertThatThrownBy(() -> validate(p)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test
    void unknownFieldIsNotSilentlyIgnored() throws Exception {
        var p = packet();
        chunk(p).put("runtimeOverride", true);
        assertThatThrownBy(() -> validate(p)).hasMessageContaining("FIELDS");
    }
    @Test
    void contentDriftIsDetectedEvenIfFreezeWasRegenerated() throws Exception {
        var p = packet();
        chunk(p).put("content", "TEST changed");
        assertThatThrownBy(() -> validate(p)).hasMessageContaining("CONTENT_HASH");
    }
    @Test
    void actualVectorRequiredHashCannotReconstructIt() throws Exception {
        var p = packet();
        chunk(p).remove("vector");
        assertThatThrownBy(() -> validate(p)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test
    void vectorDimensionAndFiniteNormAreValidated() throws Exception {
        var p = packet();
        chunk(p).putArray("vector").add(0).add(0);
        assertThatThrownBy(() -> validate(p)).hasMessageContaining("DIMENSION");
    }
    @Test
    void vectorHashDriftIsRefused() throws Exception {
        var p = packet();
        chunk(p).putArray("vector").add(3).add(2).add(1);
        assertThatThrownBy(() -> validate(p)).hasMessageContaining("VECTOR_HASH");
    }
    @Test
    void incompatibleModelCannotBeRelabelledMatched() throws Exception {
        var p = packet();
        chunk(p).put("modelFingerprint", "a".repeat(64));
        assertThatThrownBy(() -> validate(p)).hasMessageContaining("INCOMPATIBLE");
    }
    @Test
    void curatedAndProviderCorporaNeedSeparateApprovedProvenance() throws Exception {
        var p = packet();
        ((ObjectNode) p.corpus()).put("classification", "CURATED");
        assertThatThrownBy(() -> validate(p)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test
    void technicalTierCannotBecomeExpertGold() throws Exception {
        var p = packet();
        ((ObjectNode) p.gold()).put("status", "APPROVED");
        assertThatThrownBy(() -> validate(p)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test
    void protocolCannotSelfGrantQualityAcceptance() throws Exception {
        var p = packet();
        ((ObjectNode) p.protocol()).put("status", "APPROVED");
        assertThatThrownBy(() -> validate(p)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test
    void questionWithoutRelevanceRemainsUnlabeled() throws Exception {
        var p = packet();
        question(p).put("labelStatus", "LABELED");
        assertThatThrownBy(() -> validate(p)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test
    void weightedConfigCannotTuneAfterHeldOut() throws Exception {
        var p = packet();
        ((ObjectNode) p.protocol()).put("similarityWeight", .8);
        assertThatThrownBy(() -> validate(p)).hasMessageContaining("CONFIG_DRIFT");
    }
    @Test
    void fractionalBudgetsAreRefused() throws Exception {
        var p = packet();
        ((ObjectNode) p.protocol()).put("maxCalls", 4.1);
        assertThatThrownBy(() -> validate(p)).hasMessageContaining("INTEGER");
    }
    @Test
    void duplicateStableIdentityIsRefused() throws Exception {
        var p = packet();
        ((ArrayNode) p.corpus().get("chunks")).add(chunk(p).deepCopy());
        assertThatThrownBy(() -> validate(p)).hasMessageContaining("DUPLICATE");
    }
    @Test
    void sharedSourceAcrossCalibrationHeldOutIsLeakage() throws Exception {
        var p = packet();
        ((ObjectNode) p.splits().get("assignments")).put(text(question(p), "id"), "HELD_OUT");
        assertThatThrownBy(() -> validate(p)).hasMessageContaining("SPLIT_LEAKAGE");
    }
    @Test
    void sharedQuestionFamilyAcrossDifferentSourcesIsLeakage() throws Exception {
        var p = packet();
        ((ObjectNode) p.questions().get("items").get(8)).put("family", text(question(p), "family"));
        assertThatThrownBy(() -> validate(p)).hasMessageContaining("SPLIT_LEAKAGE");
    }
    @Test
    void splitMustCoverEveryQuestionExactly() throws Exception {
        var p = packet();
        ((ObjectNode) p.splits().get("assignments")).remove(text(question(p), "id"));
        assertThatThrownBy(() -> validate(p)).hasMessageContaining("COVERAGE");
    }
    @Test
    void farmZoneScopeIsNeverPretendedByGlobalKnowledgeRanking() throws Exception {
        var p = packet();
        ((ObjectNode) question(p).get("scope")).put("farmId", 2);
        assertThatThrownBy(() -> validate(p)).hasMessageContaining("SCOPED_CORPUS_UNSUPPORTED");
    }
    @Test
    void freezeRejectsChangedBytesBeforeExecution() throws Exception {
        for (var file : Files.list(INPUT).toList()) {
            Files.copy(file, temp.resolve(file.getFileName()));
        }
        Files.writeString(temp.resolve("gold.json"), "{}");
        assertThatThrownBy(() -> read(temp)).hasMessageContaining("FROZEN_INPUT_DRIFT");
    }
    @Test
    void duplicateJsonKeysAndTrailingTokensFailParsing() {
        assertThatThrownBy(() -> JSON.readTree("{\"a\":1,\"a\":2}")).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> JSON.readTree("{} {}")).isInstanceOf(Exception.class);
    }
    @Test
    void floatOverflowVectorIsRefusedBeforeQuery() throws Exception {
        var p = packet();
        chunk(p).putArray("vector").add(1e300).add(1).add(0);
        assertThatThrownBy(() -> validate(p)).hasMessageContaining("NONFINITE_VECTOR");
    }
    @Test
    void unreferencedCorpusSourceIsNotSilentlyIgnored() throws Exception {
        var p = packet();
        chunk(p).put("sourceId", UUID.randomUUID().toString()).put("revisionId", UUID.randomUUID().toString());
        assertThatThrownBy(() -> validate(p)).hasMessageContaining("CORPUS_SPLIT");
    }
    @Test
    void unrelatedSourceAndRevisionGroupsAreRefused() throws Exception {
        var p = packet();
        question(p).putArray("revisionIds").add(text(p.corpus().get("chunks").get(10), "revisionId"));
        assertThatThrownBy(() -> validate(p)).hasMessageContaining("SOURCE_REVISION_BINDING");
    }
    @Test
    void legacyLifecycleCannotPretendGovernedRevocation() throws Exception {
        var p = packet();
        ((ObjectNode) p.corpus().get("chunks").get(7)).put("state", "REVOKED");
        assertThatThrownBy(() -> validate(p)).hasMessageContaining("LEGACY_HAS_NO");
    }
}
