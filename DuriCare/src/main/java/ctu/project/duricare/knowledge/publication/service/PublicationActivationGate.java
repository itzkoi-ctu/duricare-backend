package ctu.project.duricare.knowledge.publication.service;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ctu.project.duricare.knowledge.retrieval.config.GovernedRetrievalRuntime;

/**
 * GateV1 runtime must verify the consumer, schema and explicit shared-fingerprint binding.
 */
@Component
public class PublicationActivationGate {
    private final ObjectProvider<GovernedRetrievalRuntime> integration;

    public PublicationActivationGate() {
        this.integration = null;
    }

    @Autowired
    public PublicationActivationGate(ObjectProvider<GovernedRetrievalRuntime> integration) {
        this.integration = integration;
    }

    public boolean permitsActivation() {
        var runtime = integration == null ? null : integration.getIfAvailable();
        return runtime != null && runtime.permitsActivation();
    }
}
