package ctu.project.DuriCare.knowledge.governance;

import org.springframework.ai.embedding.EmbeddingModel;

import java.util.Objects;

/**
 * Explicit binding only, not component-scanned. Provider/model revision needs separate acceptance.
 */
public final class SpringAiPublicationEmbedding implements PublicationEmbeddingPort {
    private final EmbeddingModel model;
    private final PublicationDtos.Fingerprint identity;

    public SpringAiPublicationEmbedding(EmbeddingModel model, PublicationDtos.Fingerprint verifiedIdentity) {
        this.model = Objects.requireNonNull(model);
        this.identity = Objects.requireNonNull(verifiedIdentity);
    }

    @Override
    public PublicationDtos.Fingerprint fingerprint() {
        return identity;
    }

    @Override
    public float[] embed(String exactContent) {
        if (exactContent == null || exactContent.isBlank()) throw PublicationWork.mismatch();
        // Spring AI2.0.1: embed(String), not VectorStore.add or a chat model.
        float[] vector = model.embed(exactContent);
        PublicationWorkerVerification.vector(vector, identity.dimension());
        return vector.clone();
    }
}
