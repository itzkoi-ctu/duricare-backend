package ctu.project.duricare.assistant.conversation.dto;

import java.time.Instant;
import java.util.List;

import ctu.project.duricare.assistant.conversation.entity.AgentMessage;
import ctu.project.duricare.assistant.conversation.service.ToolInvocationRecorder;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeCitations;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeCitations.Envelope;

public record MessageResponse(Long id, AgentMessage.Role role, String content, String modelUsed,
        List<ToolInvocationRecorder.Invocation> toolsUsed, Long latencyMs, Instant createdAt, Envelope citations) {
    public MessageResponse(Long id, AgentMessage.Role role, String content, String modelUsed,
            List<ToolInvocationRecorder.Invocation> toolsUsed, Long latencyMs, Instant createdAt) {
        this(id, role, content, modelUsed, toolsUsed, latencyMs, createdAt, KnowledgeCitations.none());
    }
}
