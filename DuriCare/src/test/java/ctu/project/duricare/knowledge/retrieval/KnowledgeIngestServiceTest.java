package ctu.project.duricare.knowledge.retrieval;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;

import com.google.common.util.concurrent.Futures;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.grpc.Collections.PayloadSchemaType;
import io.qdrant.client.grpc.Common.PointId;
import io.qdrant.client.grpc.Points.UpdateResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.knowledge.retrieval.service.KnowledgeIngestService;
import ctu.project.duricare.knowledge.retrieval.service.KnowledgeLoader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(OutputCaptureExtension.class)
class KnowledgeIngestServiceTest {
    private final VectorStore vectorStore = mock(VectorStore.class);
    private final QdrantClient client = mock(QdrantClient.class);

    private KnowledgeIngestService service() {
        var service = new KnowledgeIngestService(vectorStore, client, new KnowledgeLoader(new ObjectMapper()));
        ReflectionTestUtils.setField(service, "collectionName", "duricare_knowledge");
        return service;
    }

    @Test
    void reingestionUsesSameSevenIdsAndWarns(CapturedOutput output) {
        var stored = new HashMap<String, Document>();
        doAnswer(invocation -> {
            List<Document> documents = invocation.getArgument(0);
            documents.forEach(document -> stored.put(document.getId(), document));
            return null;
        }).when(vectorStore).add(anyList());
        when(client.countAsync("duricare_knowledge")).thenReturn(Futures.immediateFuture(0L),
                Futures.immediateFuture(7L));
        when(client.setPayloadAsync(ArgumentMatchers.anyString(), ArgumentMatchers.anyMap(),
                ArgumentMatchers.any(PointId.class), ArgumentMatchers.eq(true), ArgumentMatchers.isNull(),
                ArgumentMatchers.any(Duration.class)))
                .thenReturn(Futures.immediateFuture(UpdateResult.getDefaultInstance()));
        when(client.createPayloadIndexAsync(ArgumentMatchers.anyString(), ArgumentMatchers.anyString(),
                ArgumentMatchers.eq(PayloadSchemaType.Keyword), ArgumentMatchers.isNull(), ArgumentMatchers.eq(true),
                ArgumentMatchers.isNull(), ArgumentMatchers.any(Duration.class)))
                .thenReturn(Futures.immediateFuture(UpdateResult.getDefaultInstance()));

        assertThat(service().ingest()).isEqualTo(7);
        var firstIds = List.copyOf(stored.keySet());
        assertThat(service().ingest()).isEqualTo(7);
        assertThat(stored).hasSize(7);
        assertThat(stored.keySet()).containsExactlyInAnyOrderElementsOf(firstIds);
        assertThat(stored.values()).allSatisfy(document -> {
            assertThat(UUID.fromString(document.getId()).toString()).isEqualTo(document.getId());
            assertThat(document.getText()).isNotBlank();
            assertThat(document.getMetadata()).containsEntry("topic", "IRRIGATION").containsEntry("tier", "UNKNOWN");
            assertThat(document.getMetadata().get("sourceName")).isNull();
        });
        assertThat(stored.values().stream()
                .map(document -> GrowthStage.valueOf((String) document.getMetadata().get("stage"))))
                .containsExactlyInAnyOrder(GrowthStage.values());
        assertThat(output.getOut()).contains("already contains 7 points");
    }

    @Test
    void unavailableCollectionDoesNotStartEmbedding() {
        when(client.countAsync("duricare_knowledge"))
                .thenReturn(Futures.immediateFailedFuture(new IllegalStateException("Qdrant unavailable")));
        assertThatThrownBy(() -> service().ingest()).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Cannot check Qdrant");
        verifyNoInteractions(vectorStore);
    }
}
