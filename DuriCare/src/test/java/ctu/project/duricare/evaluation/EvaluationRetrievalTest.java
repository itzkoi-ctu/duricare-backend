package ctu.project.duricare.evaluation;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.knowledge.retrieval.config.KnowledgeProperties;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeHit;
import ctu.project.duricare.knowledge.retrieval.service.GovernedRetrievalService;

import static ctu.project.duricare.evaluation.EvaluationPacket.Packet;
import static ctu.project.duricare.evaluation.EvaluationPacket.read;
import static ctu.project.duricare.evaluation.EvaluationPacket.text;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class EvaluationRetrievalTest {
    @TempDir
    Path temp;
    EvaluationPacket.Packet packet;
    EvaluationRunner.Fixture f;
    @BeforeEach
    void setUp() throws Exception {
        packet = read(EvaluationPacketTest.INPUT);
        f = new EvaluationRunner.Fixture(packet, packet.questions().get("items").get(8));
    }
    GovernedRetrievalService.Pool pool() {
        return f.retrieval.pool(EvaluationPacket.text(f.port.question, "question"),
                EvaluationRunner.stage(f.port.question), EvaluationRunner.topic(f.port.question));
    }
    @Test
    void comparisonRanksExactSamePoolWithSingleFrozenQueryRead() {
        var p = pool();
        var similarity = f.retrieval.rank(p, KnowledgeProperties.Mode.SIMILARITY_ONLY);
        var weighted = f.retrieval.rank(p, KnowledgeProperties.Mode.WEIGHTED);
        assertThat(similarity.get(0).tier()).isEqualTo(KnowledgeEntry.Tier.D);
        assertThat(weighted.get(0).tier()).isEqualTo(KnowledgeEntry.Tier.A);
        assertThat(f.port.embeddings).isEqualTo(1);
        assertThat(f.port.legacyCalls).isEqualTo(1);
        assertThat(p.hits()).hasSize(3);
    }
    @Test
    void pendingRevokedSupersededStaleAndMalformedAreExcluded() {
        assertThat(pool().hits().stream().map(f::fixtureId))
                .allMatch(id -> id.endsWith("high-tier") || id.endsWith("high-similarity") || id.endsWith("legacy"));
    }
    @Test
    void productionScoresRemainBaselineWithoutWeightTuning() {
        for (var h : f.retrieval.rank(pool(), KnowledgeProperties.Mode.WEIGHTED)) {
            assertThat(h.finalScore()).isCloseTo(.7 * h.similarity() + .3 * h.tierWeight(), within(1e-12));
        }
    }
    @Test
    void rawMalformedFullPagesRefillWithinFourCallsAnd64Points() {
        f.port.malformedPrefix = 40;
        var p = pool();
        assertThat(p.hits()).hasSize(3);
        assertThat(f.port.limits).containsExactly(8, 16, 32, 64);
        assertThat(p.diagnostic().distinctPoints()).isLessThanOrEqualTo(64);
    }
    @Test
    void budgetExhaustionDoesNotInventCompleteCollectionCoverage() {
        f.port.malformedPrefix = 100;
        var p = pool();
        assertThat(p.diagnostic().status()).isEqualTo("BUDGET_EXHAUSTED");
        assertThat(p.diagnostic().distinctPoints()).isEqualTo(64);
        assertThat(p.hits()).allMatch(h -> h.provenance() == null);
    }
    @Test
    void governedVectorFailureReturnsLegacyOnlyWithUnavailableDiagnostic() {
        f.port.vectorUnavailable = true;
        var p = pool();
        assertThat(p.diagnostic().status()).isEqualTo("UNAVAILABLE");
        assertThat(p.hits()).singleElement().satisfies(h -> assertThat(h.provenance()).isNull());
    }
    @Test
    void pgFailureFailsClosedForGovernedWithoutHidingLegacy() {
        f.pgUnavailable = true;
        var p = pool();
        assertThat(p.diagnostic().status()).isEqualTo("UNAVAILABLE");
        assertThat(p.hits()).allMatch(h -> h.provenance() == null);
    }
    @Test
    void legacyFailureNeverBypassesIntoGoverned() {
        f.port.legacyUnavailable = true;
        assertThatThrownBy(this::pool).hasMessageContaining("LEGACY");
        assertThat(f.port.limits).isEmpty();
    }
    @Test
    void noAnswerAndNullFiltersFollowActualPortAndProductionCode() {
        var q = packet.questions().get("items").get(11);
        var empty = new EvaluationRunner.Fixture(packet, q);
        assertThat(empty.retrieval.pool(text(q, "question"), null, EvaluationRunner.topic(q)).hits()).isEmpty();
        var all = packet.questions().get("items").get(10);
        var any = new EvaluationRunner.Fixture(packet, all);
        assertThat(any.retrieval.pool(text(all, "question"), null, null).hits()).hasSize(5);
    }
    @Test
    void stageNullIsWildcardButOtherStageAndTopicAreNot() {
        var q = packet.questions().get("items").get(9);
        var sf = new EvaluationRunner.Fixture(packet, q);
        assertThat(sf.retrieval.pool(text(q, "question"), EvaluationRunner.stage(q), EvaluationRunner.topic(q)).hits())
                .hasSize(2);
        assertThat(sf.retrieval.pool(text(q, "question"), GrowthStage.DAU_TRAI, EvaluationRunner.topic(q)).hits())
                .hasSize(1);
    }
    @Test
    void gateBRejectsRevokeAfterGateAWithoutCallingPersistence() {
        var e = new GovernedEvidence();
        var selected = f.retrieval.rank(pool(), KnowledgeProperties.Mode.WEIGHTED);
        e.accept(selected);
        f.excluded.addAll(selected.stream().map(f::fixtureId).toList());
        var calls = new AtomicInteger();
        assertThatThrownBy(() -> f.gates.admit(e, b -> {
            calls.incrementAndGet();
            return b;
        })).isInstanceOf(GovernedEvidence.Rejected.class);
        assertThat(calls).hasValue(0);
    }
    @Test
    void gateBRejectsPgOutageAfterSelection() {
        var e = new GovernedEvidence();
        e.accept(pool().hits());
        f.pgUnavailable = true;
        assertThatThrownBy(() -> f.gates.admitAnswer(e, "TEST answer")).isInstanceOf(GovernedEvidence.Rejected.class);
    }
    @Test
    void citationCarriesExactIdentityAndContentHash() {
        var e = new GovernedEvidence();
        e.accept(pool().hits());
        String answer = f.gates.admitAnswer(e, "TEST deterministic answer");
        for (var p : e.references()) {
            assertThat(answer).contains(p.sourceId().toString(), p.revisionId().toString(), p.chunkId().toString(),
                    p.contentHash(), p.locator());
        }
    }
    @Test
    void crossRequestConcurrentExecutionDoesNotShareEvidenceOrEmbedding() throws Exception {
        var executor = Executors.newFixedThreadPool(2);
        try {
            var tasks = IntStream.range(0, 2).mapToObj(i -> executor.submit(() -> {
                var local = new EvaluationRunner.Fixture(packet, packet.questions().get("items").get(8));
                var result = local.retrieval.pool(text(local.port.question, "question"), null,
                        EvaluationRunner.topic(local.port.question));
                assertThat(local.port.embeddings).isEqualTo(1);
                return result.hits().stream().map(KnowledgeHit::id).toList();
            })).toList();
            assertThat(tasks.get(0).get(20, TimeUnit.SECONDS)).isEqualTo(tasks.get(1).get(20, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
    }
    @Test
    void productionTiesRemainStableAcrossRankModes() {
        var h = pool().hits().get(0);
        var a = new KnowledgeHit("a", "TEST", null, KnowledgeEntry.Tier.UNKNOWN, null, .5, 0, 0);
        var z = new KnowledgeHit("z", "TEST", null, KnowledgeEntry.Tier.UNKNOWN, null, .5, 0, 0);
        var p = new GovernedRetrievalService.Pool(List.of(z, a),
                new GovernedEvidence.Diagnostic("EXHAUSTED", 0, 0, "TEST"));
        for (var mode : KnowledgeProperties.Mode.values()) {
            assertThat(f.retrieval.rank(p, mode)).extracting(KnowledgeHit::id).containsExactly("a", "z");
        }
    }
    @Test
    void outputIsReproducibleAndNeverOverwritesPriorRun() throws Exception {
        var a = temp.resolve("a");
        var b = temp.resolve("b");
        EvaluationRunner.execute(packet, a);
        EvaluationRunner.execute(packet, b);
        assertThat(Files.readAllBytes(a.resolve("results.json")))
                .isEqualTo(Files.readAllBytes(b.resolve("results.json")));
        assertThatThrownBy(() -> EvaluationRunner.execute(packet, a)).hasMessageContaining("NEW_OUTPUT");
    }
    @Test
    void mutatedInMemoryManifestCannotReuseFrozenFileHashes() {
        ((ObjectNode) packet.corpus().get("chunks").get(0)).put("title", "TEST changed in memory");
        assertThatThrownBy(() -> EvaluationRunner.execute(packet, temp.resolve("bad")))
                .hasMessageContaining("IN_MEMORY_INPUT_DRIFT");
        assertThat(temp.resolve("bad")).doesNotExist();
    }
}
