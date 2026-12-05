package ctu.project.duricare.knowledge.publication.client;

import java.time.Duration;
import java.util.Objects;

import com.google.genai.Client;
import com.google.genai.errors.ApiException;
import com.google.genai.types.ClientOptions;
import com.google.genai.types.ContentEmbeddingStatistics;
import com.google.genai.types.EmbedContentConfig;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import org.springframework.ai.embedding.EmbeddingModel;

import ctu.project.duricare.knowledge.publication.dto.PublicationDtos;
import ctu.project.duricare.knowledge.publication.dto.PublicationWork;
import ctu.project.duricare.knowledge.publication.port.PublicationEmbeddingPort;
import ctu.project.duricare.knowledge.publication.service.PublicationWorkerVerification;

/**
 * Explicit binding only, not component-scanned. Provider/model revision needs separate acceptance.
 */
public final class SpringAiPublicationEmbedding implements PublicationEmbeddingPort {
    private final EmbeddingModel model;
    private final PublicationDtos.Fingerprint identity;
    private final Client sdk;
    private final String taskType;

    public static Client boundedClient(String apiKey, String baseUrl) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("PUBLICATION_EMBEDDING_CREDENTIAL_REQUIRED");
        }
        // OkHttp otherwise retries HTTP408 beneath HttpRetryOptions.attempts(1).
        var transport = new okhttp3.OkHttpClient.Builder().retryOnConnectionFailure(false).followRedirects(false)
                .followSslRedirects(false).connectTimeout(Duration.ofSeconds(10)).readTimeout(Duration.ofSeconds(30))
                .callTimeout(Duration.ofSeconds(30)).build();
        return Client.builder().vertexAI(false).apiKey(apiKey)
                .clientOptions(ClientOptions.builder().customHttpClient(transport).build())
                .httpOptions(HttpOptions.builder().baseUrl(baseUrl).apiVersion("v1beta").build()).build();
    }

    public SpringAiPublicationEmbedding(EmbeddingModel model, PublicationDtos.Fingerprint verifiedIdentity) {
        this.model = Objects.requireNonNull(model);
        this.identity = Objects.requireNonNull(verifiedIdentity);
        this.sdk = null;
        this.taskType = null;
    }

    /** Spring AI2.0.1 omits taskType at the SDK boundary. Explicit bindings use
     * the same configured Google client here; legacy model behavior is untouched. */
    public SpringAiPublicationEmbedding(Client sdk, PublicationDtos.Fingerprint identity, String taskType) {
        this.sdk = Objects.requireNonNull(sdk);
        this.identity = Objects.requireNonNull(identity);
        this.model = null;
        if (!"RETRIEVAL_DOCUMENT".equals(taskType) && !"RETRIEVAL_QUERY".equals(taskType)) {
            throw new IllegalArgumentException("PUBLICATION_EMBEDDING_TASK_INVALID");
        }
        this.taskType = taskType;
    }

    @Override
    public PublicationDtos.Fingerprint fingerprint() {
        return identity;
    }

    @Override
    public float[] embed(String exactContent) {
        if (exactContent == null || exactContent.isBlank()) {
            throw PublicationWork.mismatch();
        }
        float[] vector;
        try {
            vector = sdk == null ? model.embed(exactContent) : embedSdk(exactContent);
        } catch (PublicationWork.Failure safe) {
            throw safe;
        } catch (ApiException unavailable) {
            if (unavailable.code() == 429) {
                throw new PublicationWork.Failure("RATE_LIMITED", false);
            }
            if (unavailable.code() >= 500 || unavailable.code() == 408) {
                throw new PublicationWork.Failure("EMBEDDING_TIMEOUT", false);
            }
            throw new PublicationWork.Failure("FINGERPRINT_MISMATCH", true);
        } catch (RuntimeException unavailable) {
            // Never retain raw provider messages/causes or fall back to another model.
            throw new PublicationWork.Failure("EMBEDDING_TIMEOUT", false);
        }
        PublicationWorkerVerification.vector(vector, identity.dimension());
        return vector.clone();
    }

    private float[] embedSdk(String exactContent) {
        var config = EmbedContentConfig
                .builder().taskType(taskType).outputDimensionality(identity.dimension()).httpOptions(HttpOptions
                        .builder().timeout(30_000).retryOptions(HttpRetryOptions.builder().attempts(1).build()).build())
                .build();
        // No title/metadata, text prefix, client truncation or normalization.
        // autoTruncate is not supported by the Gemini Developer API; do not claim
        // that setting an ignored Spring option enforces provider truncation.
        var response = sdk.models.embedContent(identity.embeddingModelId(), exactContent, config);
        var embeddings = response == null ? null : response.embeddings().orElse(null);
        if (embeddings == null || embeddings.size() != 1 || embeddings.get(0) == null) {
            throw PublicationWork.mismatch();
        }
        var item = embeddings.get(0);
        if (item.statistics().flatMap(ContentEmbeddingStatistics::truncated).orElse(false)) {
            throw PublicationWork.mismatch();
        }
        var values = item.values().orElse(null);
        if (values == null || values.size() != identity.dimension() || values.stream().anyMatch(Objects::isNull)) {
            throw PublicationWork.mismatch();
        }
        float[] vector = new float[values.size()];
        for (int i = 0; i < vector.length; i++) {
            vector[i] = values.get(i);
        }
        return vector;
    }
}
