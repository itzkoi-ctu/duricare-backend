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

    @Tool(name = "searchKnowledge", description = "Search the agronomy knowledge base for soil moisture "
            + "threshold guidance relevant to a specific growth stage or situation. ALWAYS call this "
            + "tool BEFORE judging whether a soil moisture percentage is high, low, or normal. "
            + "Do not rely on general knowledge for this judgment: correct thresholds vary significantly "
            + "by growth stage and this project uses specific documented values that differ from generic "
            + "assumptions. Include the known growth stage and its meaning in the query. "
            + "Do not call this tool when the user only requests raw sensor values without interpretation. "
            + "Returned passages may describe different stages; use only guidance matching the known stage. "
            + "An empty result means no guidance is available, not permission to guess a threshold.")
    public List<String> searchKnowledge(
            @ToolParam(description = "Natural-language search query describing the soil moisture question "
                    + "and known growth stage, for example: soil moisture threshold for DAU_TRAI "
                    + "(dau trai, fruit set) stage. Do not invent a growth stage.") String query) {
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
