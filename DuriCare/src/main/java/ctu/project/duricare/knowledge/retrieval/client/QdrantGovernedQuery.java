package ctu.project.duricare.knowledge.retrieval.client;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.google.common.util.concurrent.ListenableFuture;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.WithPayloadSelectorFactory;
import io.qdrant.client.grpc.Collections;
import io.qdrant.client.grpc.Collections.Distance;
import io.qdrant.client.grpc.JsonWithInt;
import io.qdrant.client.grpc.Points;
import org.springframework.ai.document.Document;

import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.knowledge.publication.dto.PublicationDtos;
import ctu.project.duricare.knowledge.publication.port.PublicationEmbeddingPort;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedKnowledgeCandidate;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;
import ctu.project.duricare.knowledge.retrieval.port.GovernedQueryPort;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedKnowledgeRepository;

/**
 * Explicit shared-fingerprint binding, not an automatic Spring component. No startup calls.
 */
public final class QdrantGovernedQuery implements GovernedQueryPort {
    private static final Duration DEADLINE = Duration.ofSeconds(30);
    private final QdrantClient client;
    private final PublicationEmbeddingPort embedding;
    private final PublicationDtos.Fingerprint identity;
    private final String legacy, contentField;

    public QdrantGovernedQuery(QdrantClient client, PublicationEmbeddingPort verifiedEmbedding,
            PublicationDtos.Fingerprint identity, String legacy, String contentField) {
        this.client = Objects.requireNonNull(client);
        this.embedding = Objects.requireNonNull(verifiedEmbedding);
        this.identity = Objects.requireNonNull(identity);
        this.legacy = Objects.requireNonNull(legacy);
        this.contentField = Objects.requireNonNull(contentField);
        if (legacy.isBlank() || identity.collection().equals(legacy) || !identity.equals(embedding.fingerprint())
                || identity.dimension() < 1 || !"COSINE".equals(identity.distance())) {
            throw new IllegalArgumentException("Invalid shared retrieval fingerprint");
        }
    }

    public PublicationDtos.Fingerprint fingerprint() {
        return identity;
    }

    private static <T> T await(ListenableFuture<T> future) {
        try {
            return future.get(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted during knowledge retrieval");
        } catch (ExecutionException | TimeoutException e) {
            future.cancel(true);
            throw new IllegalStateException("Knowledge retrieval unavailable");
        }
    }

    private void checkCollection(String name) {
        var config = await(client.getCollectionInfoAsync(name, DEADLINE)).getConfig().getParams();
        var vectors = config.getVectorsConfig();
        if (!vectors.hasParams() || vectors.hasParamsMap() || config.hasSparseVectorsConfig()
                || vectors.getParams().getSize() != identity.dimension()
                || vectors.getParams().getDistance() != Distance.Cosine) {
            throw new IllegalStateException("Shared retrieval collection fingerprint mismatch");
        }
    }

    public float[] embed(String query) {
        // Per retrieval request, outside PG locks. Neither collection is created or repaired.
        checkCollection(legacy);
        return embedding.embed(query);
    }

    private List<Points.ScoredPoint> search(String collection, float[] vector, GrowthStage stage,
            KnowledgeEntry.Topic topic, int limit) {
        var request = Points.SearchPoints.newBuilder().setCollectionName(collection).setLimit(limit)
                .setFilter(QdrantKnowledgeCandidates.filter(stage, topic))
                .setWithPayload(WithPayloadSelectorFactory.enable(true));
        for (float n : vector) {
            request.addVector(n);
        }
        return await(client.searchAsync(request.build(), DEADLINE));
    }

    private static Object value(JsonWithInt.Value v) {
        if (v.hasNullValue()) {
            return null;
        }
        if (v.hasStringValue()) {
            return v.getStringValue();
        }
        if (v.hasIntegerValue()) {
            return v.getIntegerValue();
        }
        if (v.hasDoubleValue()) {
            return v.getDoubleValue();
        }
        // Unsupported payload shapes cannot match the exact PG scalar projection.
        return List.of();
    }

    public List<Document> legacy(float[] vector, GrowthStage stage, KnowledgeEntry.Topic topic, int limit) {
        if (limit < 1 || limit > 8) {
            throw new IllegalArgumentException("Invalid retrieval limit");
        }
        return search(legacy, vector, stage, topic, limit).stream().map(p -> {
            var metadata = new LinkedHashMap<String, Object>();
            p.getPayloadMap().forEach((k, v) -> {
                if (v.hasStringValue()) {
                    metadata.put(k, v.getStringValue());
                } else if (v.hasIntegerValue()) {
                    metadata.put(k, v.getIntegerValue());
                }
            });
            String content = (String) metadata.remove(contentField);
            return Document.builder().id(p.getId().getUuid()).text(content).metadata(metadata)
                    .score((double) p.getScore()).build();
        }).toList();
    }

    public List<GovernedKnowledgeCandidate> governed(float[] vector, GrowthStage stage, KnowledgeEntry.Topic topic,
            int limit) {
        return governedPage(vector, stage, topic, limit).points().stream().map(GovernedQueryPort.Point::candidate)
                .filter(Objects::nonNull).toList();
    }

    @Override
    public GovernedQueryPort.Page governedPage(float[] vector, GrowthStage stage, KnowledgeEntry.Topic topic,
            int limit) {
        if (limit < 1 || limit > 64) {
            throw new IllegalArgumentException("Invalid governed retrieval limit");
        }
        // Metadata outage degrades after legacy retrieval; it must not block legacy.
        checkCollection(identity.collection());
        var result = new ArrayList<GovernedQueryPort.Point>();
        for (var p : search(identity.collection(), vector, stage, topic, limit)) {
            String rawIdentity = p.getId().hasNum()
                    ? "num:" + Long.toUnsignedString(p.getId().getNum())
                    : p.getId().hasUuid() ? "invalid-uuid:" + p.getId().getUuid() : null;
            GovernedKnowledgeCandidate candidate = null;
            if (p.getId().hasUuid()) {
                try {
                    UUID id = UUID.fromString(p.getId().getUuid());
                    rawIdentity = "uuid:" + id;
                    var payload = new LinkedHashMap<String, Object>();
                    p.getPayloadMap().forEach((k, v) -> payload.put(k, value(v)));
                    candidate = new GovernedKnowledgeCandidate(id, p.getScore(), payload);
                } catch (IllegalArgumentException malformed) {
                    /* invalid candidate identity */ }
            }
            // Retain even rejected numeric/malformed/missing IDs for refill and budget accounting.
            result.add(new GovernedQueryPort.Point(rawIdentity, candidate));
        }
        return new GovernedQueryPort.Page(result);
    }
}
