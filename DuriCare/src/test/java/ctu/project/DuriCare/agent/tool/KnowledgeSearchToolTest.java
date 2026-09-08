package ctu.project.DuriCare.agent.tool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class KnowledgeSearchToolTest {
    private final VectorStore vectorStore = mock(VectorStore.class);
    private final KnowledgeSearchTool tool = new KnowledgeSearchTool(vectorStore);

    @Test
    void searchesTopTwoAndReturnsDocumentText(CapturedOutput output) {
        String query = "soil moisture threshold for RA_HOA stage";
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(
                new Document("Flowering guidance", Map.of("stage", "RA_HOA")),
                new Document("Fruit set guidance", Map.of("stage", "DAU_TRAI"))));

        assertThat(tool.searchKnowledge(query)).containsExactly("Flowering guidance", "Fruit set guidance");
        var request = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(request.capture());
        assertThat(request.getValue().getQuery()).isEqualTo(query);
        assertThat(request.getValue().getTopK()).isEqualTo(2);
        assertThat(output.getOut()).contains(query, "returned 2 results");
    }

    @Test
    void emptyMatchesReturnEmptyListAndWarn(CapturedOutput output) {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());

        assertThat(tool.searchKnowledge("RA_HOA")).isEmpty();
        assertThat(output.getOut()).contains("WARN", "No knowledge guidance found");
    }

    @Test
    void nullMatchesReturnEmptyList() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(null);

        assertThat(tool.searchKnowledge("RA_HOA")).isEmpty();
    }

    @Test
    void ignoresNullAndBlankPassages() {
        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(Arrays.asList(null, new Document(" ")));

        assertThat(tool.searchKnowledge("RA_HOA")).isEmpty();
    }

    @Test
    void blankQueryDoesNotCallVectorStore() {
        assertThat(tool.searchKnowledge(null)).isEmpty();
        assertThat(tool.searchKnowledge("  ")).isEmpty();
        verifyNoInteractions(vectorStore);
    }

    @Test
    void retrievalFailureReturnsEmptyListAndWarns(CapturedOutput output) {
        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenThrow(new IllegalStateException("Qdrant unavailable"));

        assertThat(tool.searchKnowledge("RA_HOA")).isEmpty();
        assertThat(output.getOut()).contains("WARN", "retrieval failure", "RA_HOA");
    }
}
