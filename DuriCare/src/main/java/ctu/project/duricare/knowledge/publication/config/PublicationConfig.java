package ctu.project.duricare.knowledge.publication.config;

import java.util.Map;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import ctu.project.duricare.knowledge.publication.exception.PublicationException;
import ctu.project.duricare.knowledge.publication.service.PublicationCanonical;
import ctu.project.duricare.knowledge.retrieval.config.GovernedRetrievalRuntime;

import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Fingerprint;

/**
 * Worker opt-in needs an authenticated bridge and explicit adapters; retrieval/activation remain gated.
 */
@Component
public class PublicationConfig implements InitializingBean {
    private final boolean api, worker, activation, reader;
    private final String model, revision, collection, legacyCollection;
    private final int dimension;
    private final ObjectProvider<GovernedRetrievalRuntime> integration;

    public PublicationConfig(@Value("${knowledge.publication.api-enabled:false}") boolean api,
            @Value("${knowledge.publication.worker-enabled:false}") boolean worker,
            @Value("${knowledge.publication.activation-enabled:false}") boolean activation,
            @Value("${knowledge.governed-retrieval.enabled:false}") boolean reader,
            @Value("${knowledge.publication.embedding-model-id:}") String model,
            @Value("${knowledge.publication.embedding-model-revision:}") String revision,
            @Value("${knowledge.publication.dimension:0}") int dimension,
            @Value("${knowledge.publication.collection:duricare_governed_knowledge_v1}") String collection,
            @Value("${spring.ai.vectorstore.qdrant.collection-name:}") String legacyCollection) {
        this(api, worker, activation, reader, model, revision, dimension, collection, legacyCollection, null);
    }

    @Autowired
    public PublicationConfig(@Value("${knowledge.publication.api-enabled:false}") boolean api,
            @Value("${knowledge.publication.worker-enabled:false}") boolean worker,
            @Value("${knowledge.publication.activation-enabled:false}") boolean activation,
            @Value("${knowledge.governed-retrieval.enabled:false}") boolean reader,
            @Value("${knowledge.publication.embedding-model-id:}") String model,
            @Value("${knowledge.publication.embedding-model-revision:}") String revision,
            @Value("${knowledge.publication.dimension:0}") int dimension,
            @Value("${knowledge.publication.collection:duricare_governed_knowledge_v1}") String collection,
            @Value("${spring.ai.vectorstore.qdrant.collection-name:}") String legacyCollection,
            ObjectProvider<GovernedRetrievalRuntime> integration) {
        this.api = api;
        this.worker = worker;
        this.activation = activation;
        this.reader = reader;
        this.model = model;
        this.revision = revision;
        this.dimension = dimension;
        this.collection = collection;
        this.legacyCollection = legacyCollection;
        this.integration = integration;
    }

    @Override
    public void afterPropertiesSet() {
        if (activation && !worker) {
            throw new IllegalStateException("PUBLICATION_ACTIVATION_REQUIRES_WORKER");
        }
        if (activation && !reader || reader && (!api || integration == null)) {
            throw new IllegalStateException("PUBLICATION_GATE_UNAVAILABLE: governed integration required");
        }
        if (worker && !api) {
            throw new IllegalStateException("PUBLICATION_WORKER_REQUIRES_API");
        }
        if (api) {
            fingerprint();
        }
    }

    public void requireApi() {
        if (!api) {
            throw new PublicationException(503, "publication_disabled");
        }
    }

    public boolean activationRequested() {
        return activation;
    }

    public Fingerprint fingerprint() {
        if (model.isBlank() || revision.isBlank() || model.length() > 200 || revision.length() > 200 || dimension < 1
                || dimension > 65536 || collection.isBlank() || collection.length() > 200
                || collection.equals(legacyCollection)) {
            throw new PublicationException(503, "publication_config_not_ready");
        }
        return new Fingerprint(1, model, revision, dimension, "COSINE", collection);
    }

    public static Map<String, Object> projection(Fingerprint f) {
        return PublicationCanonical.object("projectionVersion", f.projectionVersion(), "embeddingModelId",
                f.embeddingModelId(), "embeddingModelRevision", f.embeddingModelRevision(), "dimension", f.dimension(),
                "distance", f.distance(), "collection", f.collection());
    }
}
