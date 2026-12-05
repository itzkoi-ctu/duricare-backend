package ctu.project.duricare.knowledge.retrieval.client;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import io.qdrant.client.ConditionFactory;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.WithPayloadSelectorFactory;
import io.qdrant.client.grpc.Common;
import io.qdrant.client.grpc.Points;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;

/**
 * Spring AI 2.0.1's Qdrant filter converter does not implement ISNULL; use native server filtering.
 */
@Component
@RequiredArgsConstructor
public class QdrantKnowledgeCandidates {
    private final QdrantClient client;
    // Same Gemini embedding bean as the existing VectorStore; never use DeepSeek for embeddings.
    private final EmbeddingModel embeddingModel;
    @Value("${spring.ai.vectorstore.qdrant.collection-name}")
    private String collection;
    @Value("${spring.ai.vectorstore.qdrant.content-field-name:doc_content}")
    private String contentField;

    public static Common.Filter filter(GrowthStage stage, KnowledgeEntry.Topic topic) {
        var filter = Common.Filter.newBuilder();
        if (stage != null) {
            filter.addMust(ConditionFactory
                    .filter(Common.Filter.newBuilder().addShould(ConditionFactory.matchKeyword("stage", stage.name()))
                            .addShould(ConditionFactory.isNull("stage")).build()));
        }
        if (topic != null) {
            filter.addMust(ConditionFactory.matchKeyword("topic", topic.name()));
        }
        return filter.build();
    }

    public List<Document> fetch(String query, GrowthStage stage, KnowledgeEntry.Topic topic, int limit) {
        float[] vector = embeddingModel.embed(query);
        var request = Points.SearchPoints.newBuilder().setCollectionName(collection).setLimit(limit)
                .setFilter(filter(stage, topic)).setWithPayload(WithPayloadSelectorFactory.enable(true));
        for (float value : vector) {
            request.addVector(value);
        }
        try {
            return client.searchAsync(request.build()).get(30, TimeUnit.SECONDS).stream().map(point -> {
                Map<String, Object> metadata = new LinkedHashMap<>();
                point.getPayloadMap().forEach((key, value) -> {
                    if (value.hasStringValue()) {
                        metadata.put(key, value.getStringValue());
                    } else if (value.hasIntegerValue()) {
                        metadata.put(key, value.getIntegerValue());
                    }
                });
                String content = (String) metadata.remove(contentField);
                // Spring AI 2.0.1 QdrantVectorStore.toDocument exposes native cosine score as Document.score;
                // distance is separately 1-score. Preserve the same score, not the distance.
                return Document.builder().id(point.getId().getUuid()).text(content).metadata(metadata)
                        .score((double) point.getScore()).build();
            }).toList();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted during knowledge retrieval", exception);
        } catch (Exception exception) {
            throw new IllegalStateException("Knowledge retrieval failed", exception);
        }
    }
}
