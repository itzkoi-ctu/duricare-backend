package ctu.project.duricare.assistant.tool;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.knowledge.retrieval.dto.CitationEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeHit;
import ctu.project.duricare.knowledge.retrieval.service.KnowledgeSearchService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(OutputCaptureExtension.class)
class KnowledgeSearchToolTest {
    private final KnowledgeSearchService search = mock(KnowledgeSearchService.class);
    private final KnowledgeSearchTool tool = new KnowledgeSearchTool(search);

    @Test
    void passesStageAndTopicAndRecordsSourcesForCitationCheck(CapturedOutput output) {
        var hit = new KnowledgeHit("test", "guidance", "Synthetic test source", KnowledgeEntry.Tier.A, null, .8, 1,
                .86);
        when(search.search("q", GrowthStage.RA_HOA, KnowledgeEntry.Topic.IRRIGATION)).thenReturn(List.of(hit));
        var evidence = new CitationEvidence();
        var hits = tool.searchKnowledge("q", GrowthStage.RA_HOA, KnowledgeEntry.Topic.IRRIGATION,
                new ToolContext(Map.of(CitationEvidence.CONTEXT_KEY, evidence)));
        assertThat(hits).containsExactly(hit);
        evidence.check("Căn cứ: Synthetic test source (tầng A)", "test");
        assertThat(output.getOut()).doesNotContain("citation_not_in_tool_output");
        evidence.check("Căn cứ: Invented source (tầng A)", "test");
        assertThat(output.getOut()).contains("WARN", "reason=citation_not_in_tool_output");
    }

    @Test
    void failureReturnsEmptyGuidance() {
        when(search.search("q", null, null)).thenThrow(new IllegalStateException("offline"));
        assertThat(tool.searchKnowledge("q", null, null, null)).isEmpty();
    }
}
