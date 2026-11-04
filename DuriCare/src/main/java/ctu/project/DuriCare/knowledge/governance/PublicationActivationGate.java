package ctu.project.DuriCare.knowledge.governance;

import org.springframework.stereotype.Component;

/**
 * GateV1 runtime must verify the consumer, schema and explicit shared-fingerprint binding.
 */
@Component
public class PublicationActivationGate {
    private final org.springframework.beans.factory.ObjectProvider<GovernedRetrievalRuntime> integration;

    public PublicationActivationGate() {
        this.integration = null;
    }

    @org.springframework.beans.factory.annotation.Autowired
    public PublicationActivationGate(org.springframework.beans.factory.ObjectProvider<GovernedRetrievalRuntime> integration) {
        this.integration = integration;
    }

    public boolean permitsActivation() {
        var runtime = integration == null ? null : integration.getIfAvailable();
        return runtime != null && runtime.permitsActivation();
    }
}
