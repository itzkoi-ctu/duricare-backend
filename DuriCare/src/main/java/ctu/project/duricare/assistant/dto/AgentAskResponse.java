package ctu.project.duricare.assistant.dto;

import java.util.List;
import java.util.UUID;

import ctu.project.duricare.assistant.conversation.service.ToolInvocationRecorder.Invocation;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeCitations;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeCitations.Envelope;

public record AgentAskResponse(String answer, String modelUsed, UUID conversationId, List<Invocation> toolsUsed,
        Long messageId, Envelope citations, List<CareAction> careActions) {
    public AgentAskResponse {
        careActions = careActions == null ? List.of() : List.copyOf(careActions);
        if (careActions.size() > 1) {
            throw new IllegalArgumentException("At most one care entry action");
        }
    }

    public AgentAskResponse(String answer, String modelUsed, UUID conversationId, List<Invocation> toolsUsed,
            Long messageId, Envelope citations) {
        this(answer, modelUsed, conversationId, toolsUsed, messageId, citations, List.of());
    }

    public AgentAskResponse(String answer, String modelUsed, UUID conversationId, List<Invocation> toolsUsed) {
        this(answer, modelUsed, conversationId, toolsUsed, null, KnowledgeCitations.none());
    }
}
