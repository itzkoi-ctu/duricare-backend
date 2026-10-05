package ctu.project.DuriCare.agent.knowledge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.google.common.util.concurrent.Futures;
import ctu.project.DuriCare.device.enums.GrowthStage;
import io.qdrant.client.QdrantClient;
import tools.jackson.databind.ObjectMapper;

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
        when(client.countAsync("duricare_knowledge"))
                .thenReturn(Futures.immediateFuture(0L), Futures.immediateFuture(7L));
        when(client.setPayloadAsync(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyMap(),
                org.mockito.ArgumentMatchers.any(io.qdrant.client.grpc.Common.PointId.class), org.mockito.ArgumentMatchers.eq(true),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.any(java.time.Duration.class)))
                .thenReturn(Futures.immediateFuture(io.qdrant.client.grpc.Points.UpdateResult.getDefaultInstance()));
        when(client.createPayloadIndexAsync(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.eq(io.qdrant.client.grpc.Collections.PayloadSchemaType.Keyword),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.eq(true),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.any(java.time.Duration.class)))
                .thenReturn(Futures.immediateFuture(io.qdrant.client.grpc.Points.UpdateResult.getDefaultInstance()));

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
        assertThatThrownBy(() -> service().ingest())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Cannot check Qdrant");
        verifyNoInteractions(vectorStore);
    }
}
