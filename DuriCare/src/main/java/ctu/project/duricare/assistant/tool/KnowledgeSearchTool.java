package ctu.project.duricare.assistant.tool;

import java.util.List;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.knowledge.retrieval.dto.CitationEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeHit;
import ctu.project.duricare.knowledge.retrieval.service.EvidenceDiagnostics;
import ctu.project.duricare.knowledge.retrieval.service.KnowledgeSearchService;

@Component
@RequiredArgsConstructor
@Slf4j
public class KnowledgeSearchTool {
    private final KnowledgeSearchService search;

    @Tool(name = "searchKnowledge", description = "Retrieve ranked agronomic guidance and its actual sources. MUST use before threshold/procedure/care claims. Use the zone's verified growth stage (getZoneProfile first if unknown) and topic IRRIGATION, FERTILIZATION or GENERAL. Cite only sourceName/tier returned here. Null sourceName means unknown source, not authoritative attribution. Empty/irrelevant results: say 'chưa có căn cứ trong cơ sở tri thức', never invent numbers.")
    public List<KnowledgeHit> searchKnowledge(@ToolParam(description = "Agronomic question") String query,
            @ToolParam(description = "Verified zone growth stage; omit only for stage-independent guidance", required = false) GrowthStage stage,
            @ToolParam(description = "IRRIGATION, FERTILIZATION or GENERAL", required = false) KnowledgeEntry.Topic topic,
            ToolContext context) {
        log.info("AI tool invoked: searchKnowledge(query={}, stage={}, topic={})", query, stage, topic);
        try {
            var collector = context == null ? null : context.getContext().get(GovernedEvidence.CONTEXT_KEY);
            var hits = collector instanceof GovernedEvidence governed
                    ? search.search(query, stage, topic, governed)
                    : search.search(query, stage, topic);
            if (context != null
                    && context.getContext().get(CitationEvidence.CONTEXT_KEY) instanceof CitationEvidence evidence) {
                evidence.record(hits);
            }
            if (collector instanceof GovernedEvidence governed) {
                EvidenceDiagnostics.retrieved(governed, hits);
            }
            log.info("searchKnowledge returned {} results ids={} sources={}", hits.size(),
                    hits.stream().map(KnowledgeHit::id).toList(),
                    hits.stream().map(h -> h.sourceName() == null ? "UNKNOWN" : h.sourceName()).toList());
            return hits;
        } catch (GovernedEvidence.Rejected rejected) {
            throw rejected;
        } catch (RuntimeException exception) {
            if (context != null
                    && context.getContext().get(CitationEvidence.CONTEXT_KEY) instanceof CitationEvidence evidence) {
                evidence.record(List.of());
            }
            log.warn("searchKnowledge returned 0 results due to retrieval failure for query={}", query, exception);
            return List.of();
        }
    }
}
