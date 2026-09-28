package ctu.project.DuriCare.agent.tool;

import java.util.List;
import java.util.Objects;

import org.springframework.ai.document.Document;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@RequiredArgsConstructor
@Slf4j
public class KnowledgeSearchTool {
    private final VectorStore vectorStore;

    @Tool(
            name = "searchKnowledge",
            description = """
        Search DuriCare's authoritative agronomy knowledge base for information about durian
        cultivation and care.

        MUST call this tool BEFORE answering any domain-specific question about durian,
        including growth stages, cultivation practices, irrigation, soil moisture,
        fertilization, nutrients, pruning, pests, diseases, soil conditions, or other
        agricultural care guidance.

        Do NOT answer these domain-specific questions from general model knowledge when
        this tool is available. Use the retrieved knowledge as the primary source for
        the answer.

        For questions involving a specific growth stage, include that stage in the query.
        Only use retrieved passages that match the relevant growth stage. Do not invent
        a growth stage or assume one when it was not provided.

        If the search returns no relevant information, explicitly state that the
        knowledge base does not contain sufficient documented guidance. Do not invent
        missing values, thresholds, or recommendations.

        Do NOT call this tool when the user only asks for raw sensor readings without
        interpretation.
        """
    )
    public List<String> searchKnowledge(
            @ToolParam(
                    description = """
                Natural-language query for the DuriCare agronomy knowledge base.
                Include the user's actual agricultural question and any explicitly known
                durian growth stage. Do not invent a growth stage.
                """
            )
            String query) {
        log.info("AI tool invoked: searchKnowledge(query={})", query);
        if (query == null || query.isBlank()) {
            log.warn("searchKnowledge returned 0 results: query is blank");
            return List.of();
        }

        try {
            List<Document> matches = vectorStore.similaritySearch(
                    SearchRequest.builder().query(query).topK(2).build());
            List<String> content = matches == null ? List.of() : matches.stream()
                    .filter(Objects::nonNull)
                    .map(Document::getText)
                    .filter(text -> text != null && !text.isBlank())
                    .toList();
            log.info("searchKnowledge returned {} results for query={}", content.size(), query);
            if (content.isEmpty()) {
                log.warn("No knowledge guidance found for query={}", query);
            }
            return content;
        } catch (RuntimeException exception) {
            log.warn("searchKnowledge returned 0 results due to retrieval failure for query={}", query, exception);
            return List.of();
        }
    }
}
