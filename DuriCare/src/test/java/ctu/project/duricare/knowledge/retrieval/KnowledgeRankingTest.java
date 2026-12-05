package ctu.project.duricare.knowledge.retrieval;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import tools.jackson.databind.ObjectMapper;

import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.knowledge.retrieval.client.QdrantKnowledgeCandidates;
import ctu.project.duricare.knowledge.retrieval.config.KnowledgeProperties;
import ctu.project.duricare.knowledge.retrieval.config.KnowledgeProperties.Mode;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry.Tier;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry.Topic;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeHit;
import ctu.project.duricare.knowledge.retrieval.service.KnowledgeLoader;
import ctu.project.duricare.knowledge.retrieval.service.KnowledgeSearchService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.assertj.core.api.Assertions.filter;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KnowledgeRankingTest {
    private final KnowledgeProperties config = new KnowledgeProperties();
    private final QdrantKnowledgeCandidates candidates = mock(QdrantKnowledgeCandidates.class);
    private final KnowledgeSearchService service = new KnowledgeSearchService(candidates, config);

    private Document doc(String id, String tier, double score) {
        return Document.builder().id(UUID.randomUUID().toString()).text("test-only synthetic guidance")
                .metadata(Map.of("id", id, "tier", tier, "sourceName", "Synthetic " + tier)).score(score).build();
    }

    @Test
    void tierDWithHigherSimilarityLosesInWeightedButWinsInSimilarityOnly() {
        var docs = List.of(doc("d", "D", .85), doc("a", "A", .8));
        assertThat(service.rank(docs, Mode.WEIGHTED)).extracting(KnowledgeHit::id).containsExactly("a", "d");
        assertThat(service.rank(docs, Mode.SIMILARITY_ONLY)).extracting(KnowledgeHit::id).containsExactly("d", "a");
        assertThat(service.rank(docs, Mode.WEIGHTED).get(0).finalScore()).isCloseTo(.86, within(1e-9));
    }

    @Test
    void coefficientsTierWeightsAndReturnCountAreBoundFromConfig() {
        var bound = new Binder(new MapConfigurationPropertySource(
                Map.of("knowledge.rank.similarity-weight", ".6", "knowledge.rank.tier-weight", ".4",
                        "knowledge.rank.tier-weights.A", ".8", "knowledge.rank.return", "1")))
                .bind("knowledge", KnowledgeProperties.class).get();
        var ranked = new KnowledgeSearchService(candidates, bound).rank(List.of(doc("a", "A", .5), doc("d", "D", .4)),
                Mode.WEIGHTED);
        assertThat(ranked).hasSize(1);
        assertThat(ranked.get(0).tierWeight()).isEqualTo(.8);
        assertThat(ranked.get(0).finalScore()).isCloseTo(.62, within(1e-9));
    }

    @Test
    void clampsSimilarityAndDoesNotInventTierForUnsourcedPayload() {
        var document = Document.builder().id("x").text("unsourced").metadata(Map.of("tier", "A")).score(2.).build();
        var hit = service.rank(List.of(document), Mode.WEIGHTED).get(0);
        assertThat(hit.similarity()).isEqualTo(1);
        assertThat(hit.tier()).isEqualTo(Tier.UNKNOWN);
        assertThat(hit.sourceName()).isNull();
        config.setMinFinalScore(.9);
        assertThat(service.rank(List.of(document), Mode.WEIGHTED)).isEmpty();
    }

    @Test
    void compareUsesExactlyOneCandidateFetch() {
        when(candidates.fetch("q", GrowthStage.RA_HOA, Topic.IRRIGATION, 8)).thenReturn(List.of(doc("a", "A", .8)));
        assertThat(service.compare("q", GrowthStage.RA_HOA, Topic.IRRIGATION).weighted()).hasSize(1);
        verify(candidates, times(1)).fetch("q", GrowthStage.RA_HOA, Topic.IRRIGATION, 8);
    }

    private List<KnowledgeEntry> load(String json) {
        return new KnowledgeLoader(new ObjectMapper())
                .load(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void loaderRejectsDuplicateIdsBadTierAndBadStage() {
        String entry = "{\"id\":\"x\",\"topic\":\"GENERAL\",\"stage\":null,\"content\":\"text\",\"source\":null}";
        assertThatThrownBy(() -> load("[" + entry + "," + entry + "]"))
                .hasMessageContaining("Duplicate knowledge id: x");
        assertThatThrownBy(() -> load(
                "[" + entry.replace("\"source\":null", "\"source\":{\"name\":\"test\",\"tier\":\"Z\"}") + "]"))
                .hasMessageContaining("tier");
        assertThatThrownBy(() -> load("[" + entry.replace("\"stage\":null", "\"stage\":\"INVALID\"") + "]"))
                .hasMessageContaining("stage");
        assertThat(load("[" + entry + "]").get(0).tier()).isEqualTo(Tier.UNKNOWN);
    }

    @Test
    void stageFilterMatchesSpecificPlusNullStageAndCombinesTopic() {
        var filter = QdrantKnowledgeCandidates.filter(GrowthStage.RA_HOA, Topic.IRRIGATION);
        var stageFilter = filter.getMust(0).getFilter();
        assertThat(stageFilter.getShouldCount()).isEqualTo(2);
        assertThat(stageFilter.getShould(0).getField().getMatch().getKeyword()).isEqualTo("RA_HOA");
        assertThat(stageFilter.getShould(1).getIsNull().getKey()).isEqualTo("stage");
        assertThat(filter.getMust(1).getField().getMatch().getKeyword()).isEqualTo("IRRIGATION");
        assertThat(QdrantKnowledgeCandidates.filter(null, null).getMustCount()).isZero();
    }
}
