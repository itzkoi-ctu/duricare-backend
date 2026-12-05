package ctu.project.duricare.knowledge.retrieval.service;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import io.qdrant.client.PointIdFactory;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.ValueFactory;
import io.qdrant.client.grpc.Collections.PayloadSchemaType;
import io.qdrant.client.grpc.Common;
import io.qdrant.client.grpc.JsonWithInt;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;

@Service
@RequiredArgsConstructor
@Slf4j
public class KnowledgeIngestService {
    private final VectorStore vectorStore;
    private final QdrantClient qdrantClient;
    private final KnowledgeLoader loader;
    @Value("${spring.ai.vectorstore.qdrant.collection-name}")
    private String collectionName;

    public int ingest() {
        return ingest(false);
    }

    public synchronized int ingest(boolean replace) {
        // Validate everything before clearing any data or starting embedding calls.
        var entries = loader.load();
        List<Document> documents = entries.stream().map(KnowledgeIngestService::document).toList();
        long existing = countPoints();
        // Qdrant Cloud strict mode requires indexes before metadata filtering is allowed.
        for (String field : List.of("stage", "topic")) {
            try {
                qdrantClient.createPayloadIndexAsync(collectionName, field, PayloadSchemaType.Keyword, null, true, null,
                        Duration.ofSeconds(30)).get(30, TimeUnit.SECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while indexing knowledge metadata", exception);
            } catch (Exception exception) {
                throw new IllegalStateException("Cannot index knowledge field: " + field, exception);
            }
        }
        if (replace) {
            try {
                qdrantClient.deleteAsync(collectionName, Common.Filter.getDefaultInstance()).get(30, TimeUnit.SECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while clearing knowledge collection", exception);
            } catch (Exception exception) {
                throw new IllegalStateException("Cannot clear knowledge collection", exception);
            }
        } else if (existing > 0) {
            log.warn("Collection {} already contains {} points; upserting stable IDs", collectionName, existing);
        }
        vectorStore.add(documents);
        // Document metadata forbids null in Spring AI 2.0.1. Write explicit JSON nulls natively
        // after embedding/upsert, including clearing a previously attributed source on an edited entry.
        for (KnowledgeEntry entry : entries) {
            Map<String, JsonWithInt.Value> payload = new LinkedHashMap<>();
            metadata(entry).forEach((key, value) -> payload.put(key,
                    value == null
                            ? ValueFactory.nullValue()
                            : value instanceof Integer number
                                    ? ValueFactory.value(number.longValue())
                                    : ValueFactory.value(value.toString())));
            try {
                qdrantClient.setPayloadAsync(collectionName, payload,
                        PointIdFactory.id(UUID.fromString(pointId(entry.id()))), true, null, Duration.ofSeconds(30))
                        .get(30, TimeUnit.SECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while writing knowledge metadata", exception);
            } catch (Exception exception) {
                throw new IllegalStateException("Cannot write knowledge metadata: " + entry.id(), exception);
            }
        }
        log.info("Knowledge ingestion collection={} mode={} entries={} pointCount={}", collectionName,
                replace ? "replace" : "upsert", documents.size(), countPoints());
        return documents.size();
    }

    public static Document document(KnowledgeEntry entry) {
        var metadata = metadata(entry);
        metadata.values().removeIf(Objects::isNull);
        return new Document(pointId(entry.id()), entry.content(), metadata);
    }

    private static String pointId(String slug) {
        return UUID.nameUUIDFromBytes(slug.getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static Map<String, Object> metadata(KnowledgeEntry entry) {
        var source = entry.source();
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("id", entry.id());
        metadata.put("topic", entry.topic().name());
        metadata.put("stage", entry.stage() == null ? null : entry.stage().name());
        metadata.put("tier", entry.tier().name());
        metadata.put("sourceName", source == null ? null : source.name());
        metadata.put("sourceUrl", source == null ? null : source.url());
        metadata.put("year", source == null ? null : source.year());
        return metadata;
    }

    public long countPoints() {
        try {
            return qdrantClient.countAsync(collectionName).get(15, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while checking Qdrant collection", exception);
        } catch (Exception exception) {
            throw new IllegalStateException("Cannot check Qdrant collection before ingestion", exception);
        }
    }
}
