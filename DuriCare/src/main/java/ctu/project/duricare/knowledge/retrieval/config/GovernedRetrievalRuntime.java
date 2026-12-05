package ctu.project.duricare.knowledge.retrieval.config;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.DependsOn;
import org.springframework.stereotype.Component;

import ctu.project.duricare.knowledge.publication.config.PublicationConfig;
import ctu.project.duricare.knowledge.publication.repository.PublicationSchema;
import ctu.project.duricare.knowledge.retrieval.port.GovernedQueryPort;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedEvidenceSchema;

/**
 * GateV1 capability check: code, schema, receipts and explicit adapter contract, no network.
 */
@Component
@DependsOn("entityManagerFactory")
public class GovernedRetrievalRuntime implements InitializingBean {
    private final boolean enabled;
    private final int rounds;
    private final PublicationConfig config;
    private final PublicationSchema publication;
    private final GovernedEvidenceSchema evidence;
    private final KnowledgeProperties properties;
    private final ObjectProvider<GovernedQueryPort> ports;

    public GovernedRetrievalRuntime(@Value("${knowledge.governed-retrieval.enabled:false}") boolean enabled,
            @Value("${knowledge.governed-retrieval.max-model-rounds:8}") int rounds, PublicationConfig config,
            PublicationSchema publication, GovernedEvidenceSchema evidence, KnowledgeProperties properties,
            ObjectProvider<GovernedQueryPort> ports) {
        this.enabled = enabled;
        this.rounds = rounds;
        this.config = config;
        this.publication = publication;
        this.evidence = evidence;
        this.properties = properties;
        this.ports = ports;
    }

    public boolean enabled() {
        return enabled;
    }

    public int maxModelRounds() {
        return rounds;
    }

    @Override
    public void afterPropertiesSet() {
        if (enabled) {
            requireReady();
        }
    }

    public GovernedQueryPort requireReady() {
        if (!enabled) {
            throw new IllegalStateException("GOVERNED_RETRIEVAL_DISABLED");
        }
        config.requireApi();
        properties.validate();
        if (properties.getRank().getCandidates() > 8 || rounds < 1 || rounds > 8) {
            throw new IllegalStateException("GOVERNED_BUDGET_INVALID");
        }
        var all = ports.stream().toList();
        if (all.size() != 1 || !config.fingerprint().equals(all.get(0).fingerprint())) {
            throw new IllegalStateException("GOVERNED_SHARED_FINGERPRINT_BINDING_REQUIRED");
        }
        publication.requireWorkerReady();
        evidence.requireReady();
        return all.get(0);
    }

    public boolean permitsActivation() {
        if (!enabled) {
            return false;
        }
        requireReady();
        return true;
    }
}
