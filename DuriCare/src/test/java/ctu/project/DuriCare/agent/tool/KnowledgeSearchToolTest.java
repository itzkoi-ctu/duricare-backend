package ctu.project.DuriCare.agent.tool;

import java.util.List;
import java.util.Map;

import ctu.project.DuriCare.agent.knowledge.*;
import ctu.project.DuriCare.device.enums.GrowthStage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.boot.test.system.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OutputCaptureExtension.class)
class KnowledgeSearchToolTest {
    private final KnowledgeSearchService search = mock(KnowledgeSearchService.class);
    private final KnowledgeSearchTool tool = new KnowledgeSearchTool(search);

    @Test
    void passesStageAndTopicAndRecordsSourcesForCitationCheck(CapturedOutput output) {
        var hit = new KnowledgeHit("test", "guidance", "Synthetic test source", KnowledgeEntry.Tier.A, null, .8, 1, .86);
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
