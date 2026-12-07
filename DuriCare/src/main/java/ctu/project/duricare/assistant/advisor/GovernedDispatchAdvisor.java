package ctu.project.duricare.assistant.advisor;

import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.stereotype.Component;

import ctu.project.duricare.knowledge.retrieval.config.GovernedRetrievalRuntime;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence.RejectionReason;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.service.EvidenceDiagnostics.Phase;
import ctu.project.duricare.knowledge.retrieval.service.EvidenceDiagnostics;
import ctu.project.duricare.knowledge.retrieval.service.GovernedGateService;

/**
 * Runs inside the tool-calling loop, after callbacks and before each model dispatch.
 */
@Component
public class GovernedDispatchAdvisor implements CallAdvisor {
    private final GovernedRetrievalRuntime runtime;
    private final GovernedGateService gates;

    public GovernedDispatchAdvisor(GovernedRetrievalRuntime runtime, GovernedGateService gates) {
        this.runtime = runtime;
        this.gates = gates;
    }

    public String getName() {
        return "DuriCareGovernedGateV1";
    }

    public int getOrder() {
        return Integer.MAX_VALUE - 90;
    }

    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        if (runtime.enabled()) {
            Object value = request.prompt().getOptions() instanceof ToolCallingChatOptions options
                    ? options.getToolContext().get(GovernedEvidence.CONTEXT_KEY)
                    : null;
            if (!(value instanceof GovernedEvidence evidence)) {
                throw new GovernedEvidence.Rejected();
            }
            evidence.toolRound(runtime.maxModelRounds());
            try {
                if (evidence.used() && gates.acceptSelected(evidence.selected()).size() != evidence.selected().size()) {
                    evidence.reject(RejectionReason.REFERENCE_NOT_ELIGIBLE);
                }
            } catch (RuntimeException unavailable) {
                EvidenceDiagnostics.rejected(evidence, Phase.MODEL_DISPATCH,
                        RejectionReason.DISPATCH_VALIDATION_FAILED, unavailable);
                evidence.discard();
                throw new GovernedEvidence.Rejected();
            }
        }
        // No database transaction/lock spans this external model call.
        return chain.nextCall(request);
    }
}
