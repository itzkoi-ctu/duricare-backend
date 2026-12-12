package ctu.project.duricare.assistant.conversation.dto;

import java.time.Instant;
import java.util.List;

import ctu.project.duricare.assistant.conversation.entity.AgentMessage;
import ctu.project.duricare.assistant.conversation.service.ToolInvocationRecorder;
import ctu.project.duricare.assistant.dto.CareAction;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeCitations;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeCitations.Envelope;

public record MessageResponse(Long id, AgentMessage.Role role, String content, String modelUsed,
        List<ToolInvocationRecorder.Invocation> toolsUsed, Long latencyMs, Instant createdAt, Envelope citations,
        List<CareAction> careActions) {
    public MessageResponse {
        careActions = careActions == null ? List.of() : List.copyOf(careActions);
        if (careActions.size() > 1) {
            throw new IllegalArgumentException("At most one care entry action");
        }
    }

    public MessageResponse(Long id, AgentMessage.Role role, String content, String modelUsed,
            List<ToolInvocationRecorder.Invocation> toolsUsed, Long latencyMs, Instant createdAt, Envelope citations) {
        this(id, role, content, modelUsed, toolsUsed, latencyMs, createdAt, citations, List.of());
    }

    public MessageResponse(Long id, AgentMessage.Role role, String content, String modelUsed,
            List<ToolInvocationRecorder.Invocation> toolsUsed, Long latencyMs, Instant createdAt) {
        this(id, role, content, modelUsed, toolsUsed, latencyMs, createdAt, KnowledgeCitations.none());
    }
}
