package ctu.project.DuriCare.agent.knowledge;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import ctu.project.DuriCare.device.enums.GrowthStage;
import io.qdrant.client.QdrantClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
@Slf4j
public class KnowledgeIngestService {
    private static final String CATEGORY = "soil_moisture_threshold";
    private final VectorStore vectorStore;
    private final QdrantClient qdrantClient;
    private final ObjectMapper objectMapper;

    @Value("${spring.ai.vectorstore.qdrant.collection-name}")
    private String collectionName;

    public synchronized int ingest() {
        List<Document> documents = loadDocuments();
        long existingCount = countPoints();
        if (existingCount > 0) {
            log.warn("Collection {} already contains {} points. Re-ingestion will re-embed and "
                    + "upsert the seven stage documents using stable IDs.", collectionName, existingCount);
        }
        vectorStore.add(documents);
        log.info("Ingested {} knowledge documents into collection {}", documents.size(), collectionName);
        return documents.size();
    }

    private List<Document> loadDocuments() {
        KnowledgeChunk[] chunks;
        try (var input = new ClassPathResource("knowledge/soil-moisture-thresholds.json").getInputStream()) {
            chunks = objectMapper.readValue(input, KnowledgeChunk[].class);
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read soil moisture knowledge resource", exception);
        }
        if (chunks == null || chunks.length != GrowthStage.values().length) {
            throw new IllegalStateException("Knowledge must contain exactly seven growth stages");
        }
        var stages = EnumSet.noneOf(GrowthStage.class);
        for (KnowledgeChunk chunk : chunks) {
            if (chunk == null || chunk.stage() == null || chunk.content() == null
                    || chunk.content().isBlank() || !stages.add(chunk.stage())) {
                throw new IllegalStateException("Each knowledge chunk needs a unique stage and nonblank content");
            }
        }
        return Arrays.stream(chunks).map(chunk -> {
            // Qdrant accepts UUID IDs; deterministic IDs prevent duplicates on retry.
            String id = UUID.nameUUIDFromBytes((CATEGORY + ":" + chunk.stage().name())
                    .getBytes(StandardCharsets.UTF_8)).toString();
            return new Document(id, chunk.content(),
                    Map.of("stage", chunk.stage().name(), "category", CATEGORY));
        }).toList();
    }

    private long countPoints() {
        try {
            return qdrantClient.countAsync(collectionName).get(15, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while checking Qdrant collection", exception);
        } catch (ExecutionException | TimeoutException exception) {
            throw new IllegalStateException("Cannot check Qdrant collection before ingestion", exception);
        }
    }

    public record KnowledgeChunk(GrowthStage stage, String content) {
    }
}
